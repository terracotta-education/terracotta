package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncEventListenerTest {

    @Mock private LmsGradeSyncSender lmsGradeSyncSender;
    @Mock private LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;

    private LmsGradeSyncEventListener listener;

    @BeforeEach
    void beforeEach() {
        listener = new LmsGradeSyncEventListener(lmsGradeSyncSender, lmsGradeSyncRetrySchedulerService);
    }

    @Test
    void testSendsEachGrade() throws Exception {
        listener.handle(new LmsGradeSyncEvent(List.of(1L, 2L), false));

        verify(lmsGradeSyncSender).send(1L, false);
        verify(lmsGradeSyncSender).send(2L, false);
        verify(lmsGradeSyncRetrySchedulerService, never()).schedule(anyLong(), anyBoolean());
    }

    @Test
    void testRetriesAConnectionFailureAndKeepsGoing() throws Exception {
        doThrow(new ConnectionException("Read timed out")).when(lmsGradeSyncSender).send(1L, true);

        listener.handle(new LmsGradeSyncEvent(List.of(1L, 2L), true));

        verify(lmsGradeSyncRetrySchedulerService).schedule(1L, true);
        verify(lmsGradeSyncSender).send(2L, true);
    }

    @Test
    void testRetriesAnIoFailure() throws Exception {
        doThrow(new IOException("Connection reset")).when(lmsGradeSyncSender).send(1L, true);

        listener.handle(new LmsGradeSyncEvent(List.of(1L), true));

        verify(lmsGradeSyncRetrySchedulerService).schedule(1L, true);
    }

    @Test
    void testAnUnexpectedFailureDoesntStopTheOthersOrRetry() throws Exception {
        doThrow(new IllegalStateException("unexpected")).when(lmsGradeSyncSender).send(1L, false);

        listener.handle(new LmsGradeSyncEvent(List.of(1L, 2L), false));

        verify(lmsGradeSyncSender).send(2L, false);
        verify(lmsGradeSyncRetrySchedulerService, never()).schedule(anyLong(), anyBoolean());
    }

}
