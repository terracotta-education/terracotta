package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncCoalescerTest {

    @Mock private LmsGradeSyncSender lmsGradeSyncSender;
    @Mock private LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;

    private LmsGradeSyncCoalescer coalescer;

    // sends run on the timer's thread instead of the app's pool, so the tests can wait on them
    private LmsGradeSyncCoalescer coalescer(long quietMillis, long maxWaitMillis) {
        coalescer = new LmsGradeSyncCoalescer(lmsGradeSyncSender, lmsGradeSyncRetrySchedulerService, Runnable::run, quietMillis, maxWaitMillis);

        return coalescer;
    }

    @AfterEach
    void afterEach() {
        if (coalescer != null) {
            coalescer.sendPendingNow();
        }
    }

    private static LmsGradeSyncEvent.Grade grade(long submissionId, long participantId) {
        return new LmsGradeSyncEvent.Grade(submissionId, participantId, 7L);
    }

    @Test
    void testSendsEachStudentsGrade() throws Exception {
        coalescer(50, 1000);

        coalescer.queue(grade(1L, 10L), false);
        coalescer.queue(grade(2L, 20L), false);

        verify(lmsGradeSyncSender, timeout(2000)).send(1L, false);
        verify(lmsGradeSyncSender, timeout(2000)).send(2L, false);
        verify(lmsGradeSyncRetrySchedulerService, never()).schedule(anyLong(), anyBoolean());
    }

    // the grading page's save for a student with two attempts: the submissions update, then a
    // report for each attempt
    @Test
    void testSendsAStudentsGradeOnceForABurstOfChanges() throws Exception {
        coalescer(200, 5000);

        coalescer.queue(grade(358L, 1347L), false);
        coalescer.queue(grade(358L, 1347L), false);
        coalescer.queue(grade(326L, 1347L), false);

        verify(lmsGradeSyncSender, timeout(2000)).send(326L, false);
        verify(lmsGradeSyncSender, after(500).times(1)).send(anyLong(), anyBoolean());
    }

    @Test
    void testAStudentsOwnSubmissionInTheBurstSendsTheStudentExtensions() throws Exception {
        coalescer(200, 5000);

        coalescer.queue(grade(1L, 10L), true);
        coalescer.queue(grade(1L, 10L), false);

        verify(lmsGradeSyncSender, timeout(2000)).send(1L, true);
    }

    @Test
    void testSendsAgainForAChangeAfterTheGradeWasSent() throws Exception {
        coalescer(50, 1000);

        coalescer.queue(grade(1L, 10L), false);
        verify(lmsGradeSyncSender, timeout(2000)).send(1L, false);

        coalescer.queue(grade(1L, 10L), false);
        verify(lmsGradeSyncSender, timeout(2000).times(2)).send(1L, false);
    }

    // changes that keep coming don't hold the grade back past the longest wait
    @Test
    void testSendsByTheLongestWaitWhileChangesKeepComing() throws Exception {
        coalescer(300, 400);

        for (int i = 0; i < 8; i++) {
            coalescer.queue(grade(1L, 10L), false);
            Thread.sleep(100);
        }

        verify(lmsGradeSyncSender, timeout(100).atLeastOnce()).send(1L, false);
    }

    @Test
    void testRetriesAConnectionFailure() throws Exception {
        coalescer(0, 0);
        doThrow(new ConnectionException("Read timed out")).when(lmsGradeSyncSender).send(1L, true);

        coalescer.queue(grade(1L, 10L), true);

        verify(lmsGradeSyncRetrySchedulerService, timeout(2000)).schedule(1L, true);
    }

    @Test
    void testRetriesAnIoFailure() throws Exception {
        coalescer(0, 0);
        doThrow(new IOException("Connection reset")).when(lmsGradeSyncSender).send(1L, true);

        coalescer.queue(grade(1L, 10L), true);

        verify(lmsGradeSyncRetrySchedulerService, timeout(2000)).schedule(1L, true);
    }

    @Test
    void testDoesntRetryAnUnexpectedFailure() throws Exception {
        coalescer(0, 0);
        doThrow(new IllegalStateException("unexpected")).when(lmsGradeSyncSender).send(1L, false);

        coalescer.queue(grade(1L, 10L), false);
        coalescer.queue(grade(2L, 20L), false);

        verify(lmsGradeSyncSender, timeout(2000)).send(2L, false);
        verify(lmsGradeSyncRetrySchedulerService, after(200).never()).schedule(anyLong(), anyBoolean());
    }

    @Test
    void testSendsWaitingGradesAtShutdown() throws Exception {
        coalescer(60000, 60000);

        coalescer.queue(grade(1L, 10L), false);
        verify(lmsGradeSyncSender, after(200).never()).send(anyLong(), anyBoolean());

        coalescer.sendPendingNow();

        verify(lmsGradeSyncSender).send(1L, false);
        coalescer = null;
    }

}
