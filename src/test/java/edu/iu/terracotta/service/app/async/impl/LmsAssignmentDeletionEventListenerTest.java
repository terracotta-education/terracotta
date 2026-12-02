package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.dao.model.event.LmsAssignmentDeletionEvent;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

@ExtendWith(MockitoExtension.class)
class LmsAssignmentDeletionEventListenerTest {

    private static final LmsAssignmentDeletion FIRST = new LmsAssignmentDeletion(7L, "course-1", "1", "Week 1", null);
    private static final LmsAssignmentDeletion SECOND = new LmsAssignmentDeletion(7L, "course-1", "2", "Week 2", null);

    @Mock private LmsAssignmentDeletionSchedulerService lmsAssignmentDeletionSchedulerService;

    @InjectMocks private LmsAssignmentDeletionEventListener listener;

    @Test
    void testQueuesEachDelete() {
        listener.handle(new LmsAssignmentDeletionEvent(List.of(FIRST, SECOND)));

        verify(lmsAssignmentDeletionSchedulerService).schedule(FIRST);
        verify(lmsAssignmentDeletionSchedulerService).schedule(SECOND);
    }

    @Test
    void testOneFailureDoesntStopTheOthers() {
        doThrow(new IllegalStateException("database down")).when(lmsAssignmentDeletionSchedulerService).schedule(FIRST);

        listener.handle(new LmsAssignmentDeletionEvent(List.of(FIRST, SECOND)));

        verify(lmsAssignmentDeletionSchedulerService).schedule(SECOND);
    }

}
