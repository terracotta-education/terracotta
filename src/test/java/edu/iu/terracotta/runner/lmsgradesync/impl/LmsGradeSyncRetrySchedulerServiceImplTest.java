package edu.iu.terracotta.runner.lmsgradesync.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.task.SchedulableInstance;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.runner.lmsgradesync.configuration.LmsGradeSyncRetrySchedulerRunner;
import edu.iu.terracotta.runner.lmsgradesync.model.LmsGradeSyncRetry;
import edu.iu.terracotta.service.app.SubmissionService;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncRetrySchedulerServiceImplTest {

    @Mock private ObjectProvider<SchedulerClient> schedulerClientProvider;
    @Mock private SchedulerClient schedulerClient;
    @Mock private SubmissionRepository submissionRepository;
    @Mock private SubmissionService submissionService;

    private LmsGradeSyncRetrySchedulerServiceImpl service;

    @BeforeEach
    void beforeEach() {
        service = new LmsGradeSyncRetrySchedulerServiceImpl(schedulerClientProvider, submissionRepository, submissionService);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "delayMinutes", 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testScheduleQueuesTheSubmissionOnce() {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);
        when(schedulerClient.scheduleIfNotExists(any(SchedulableInstance.class))).thenReturn(true);
        Instant before = Instant.now();

        service.schedule(42L, true);

        ArgumentCaptor<SchedulableInstance<LmsGradeSyncRetry>> captor = ArgumentCaptor.forClass(SchedulableInstance.class);
        verify(schedulerClient).scheduleIfNotExists(captor.capture());
        SchedulableInstance<LmsGradeSyncRetry> scheduled = captor.getValue();
        assertEquals(LmsGradeSyncRetrySchedulerRunner.TASK_NAME, scheduled.getTaskName());
        // one task per submission, so a second failure doesn't queue it again
        assertEquals("42", scheduled.getId());
        assertEquals(new LmsGradeSyncRetry(42L, true), scheduled.getTaskInstance().getData());
        Instant at = scheduled.getNextExecutionTime(Instant.now());
        assertTrue(!at.isBefore(before.plus(Duration.ofMinutes(1))) && at.isBefore(Instant.now().plus(Duration.ofMinutes(2))), at.toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testScheduleWhenAlreadyQueuedDoesNothingMore() {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);
        when(schedulerClient.scheduleIfNotExists(any(SchedulableInstance.class))).thenReturn(false);

        assertDoesNotThrow(() -> service.schedule(42L, true));
    }

    @Test
    void testScheduleWhenTurnedOffQueuesNothing() {
        ReflectionTestUtils.setField(service, "enabled", false);
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);

        service.schedule(42L, true);

        verifyNoInteractions(schedulerClient);
    }

    @Test
    void testScheduleWithoutASchedulerQueuesNothing() {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(null);

        assertDoesNotThrow(() -> service.schedule(42L, true));
    }

    @Test
    void testRetrySendsTheGrade() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);

        service.retry(new LmsGradeSyncRetry(42L, true));

        verify(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);
    }

    @Test
    void testRetryForADeletedSubmissionSendsNothing() throws Exception {
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(null);

        service.retry(new LmsGradeSyncRetry(42L, true));

        verify(submissionService, never()).sendSubmissionGradeToLmsWithLti(any(), any(Boolean.class));
    }

    @Test
    void testRetryRethrowsAConnectionFailureSoItsTriedAgain() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new ConnectionException("Read timed out")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(ConnectionException.class, () -> service.retry(new LmsGradeSyncRetry(42L, true)));
    }

    @Test
    void testRetryRethrowsAnIoFailureSoItsTriedAgain() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new IOException("Connection reset")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(IOException.class, () -> service.retry(new LmsGradeSyncRetry(42L, true)));
    }

    @Test
    void testRetryDoesntRethrowAFailureTryingAgainCantFix() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new DataServiceException("Error 136: The assignment is not linked to any LMS assignment")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertDoesNotThrow(() -> service.retry(new LmsGradeSyncRetry(42L, true)));
    }

}
