package edu.iu.terracotta.runner.lmsassignmentdelete.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.task.SchedulableInstance;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsAssignment;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiClient;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.configuration.LmsAssignmentDeletionSchedulerRunner;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

@ExtendWith(MockitoExtension.class)
class LmsAssignmentDeletionSchedulerServiceImplTest {

    private static final LmsAssignmentDeletion DELETION = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}");

    @Mock private ObjectProvider<SchedulerClient> schedulerClientProvider;
    @Mock private SchedulerClient schedulerClient;
    @Mock private LtiUserRepository ltiUserRepository;
    @Mock private ApiClient apiClient;
    @Mock private LtiUserEntity instructor;
    @Mock private LmsAssignment lmsAssignment;
    @Mock private ObjectProvider<LmsAssignmentDeletionSchedulerService> self;

    private LmsAssignmentDeletionSchedulerServiceImpl service;

    @BeforeEach
    void beforeEach() {
        service = new LmsAssignmentDeletionSchedulerServiceImpl(schedulerClientProvider, ltiUserRepository, apiClient, self);
        // the proxy, in the app; the service itself here
        lenient().when(self.getObject()).thenReturn(service);
        ReflectionTestUtils.setField(service, "enabled", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testScheduleQueuesTheDeleteNow() {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);

        service.schedule(DELETION);

        ArgumentCaptor<SchedulableInstance<LmsAssignmentDeletion>> captor = ArgumentCaptor.forClass(SchedulableInstance.class);
        verify(schedulerClient).scheduleIfNotExists(captor.capture());
        assertEquals(LmsAssignmentDeletionSchedulerRunner.TASK_NAME, captor.getValue().getTaskName());
        assertEquals("7-course-1-42", captor.getValue().getId());
        assertEquals(DELETION, captor.getValue().getTaskInstance().getData());
        verifyNoInteractions(apiClient);
    }

    // the task couldn't be stored (the data once couldn't be written to the table): it's deleted
    // now instead of being left in the LMS
    @Test
    void testScheduleThatCantBeQueuedDeletesRightAway() throws Exception {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);
        when(schedulerClient.scheduleIfNotExists(ArgumentMatchers.<SchedulableInstance<LmsAssignmentDeletion>>any())).thenThrow(new IllegalStateException("Failed to add new execution"));
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenReturn(Optional.of(lmsAssignment));

        service.schedule(DELETION);

        verify(apiClient).deleteAssignmentInLms(lmsAssignment, "course-1", instructor);
    }

    // through the proxy, so the delete has its transaction: calling delete() on itself skipped it,
    // and loading the instructor's LMS connection details failed with no session
    @Test
    void testScheduleDeletesRightAwayThroughTheProxy() throws Exception {
        LmsAssignmentDeletionSchedulerService proxy = mock(LmsAssignmentDeletionSchedulerService.class);
        when(self.getObject()).thenReturn(proxy);
        when(schedulerClientProvider.getIfAvailable()).thenReturn(null);

        service.schedule(DELETION);

        verify(proxy).delete(DELETION);
        verifyNoInteractions(apiClient);
    }

    @Test
    void testScheduleWithoutASchedulerDeletesRightAway() throws Exception {
        when(schedulerClientProvider.getIfAvailable()).thenReturn(null);
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenReturn(Optional.of(lmsAssignment));

        service.schedule(DELETION);

        verify(apiClient).deleteAssignmentInLms(lmsAssignment, "course-1", instructor);
    }

    @Test
    void testScheduleWhenTurnedOffDeletesRightAwayAndLogsAFailure() throws Exception {
        ReflectionTestUtils.setField(service, "enabled", false);
        when(schedulerClientProvider.getIfAvailable()).thenReturn(schedulerClient);
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenThrow(new ApiException("down"));

        assertDoesNotThrow(() -> service.schedule(DELETION));

        verifyNoInteractions(schedulerClient);
    }

    @Test
    void testDeleteDeletesTheAssignmentWithItsMetadata() throws Exception {
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenReturn(Optional.of(lmsAssignment));

        service.delete(DELETION);

        verify(lmsAssignment).setMetadata("{\"a\":1}");
        verify(apiClient).deleteAssignmentInLms(lmsAssignment, "course-1", instructor);
    }

    @Test
    void testDeleteOfAnAssignmentAlreadyGoneIsDone() throws Exception {
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenReturn(Optional.empty());

        service.delete(DELETION);

        verify(apiClient, never()).deleteAssignmentInLms(any(LmsAssignment.class), anyString(), any());
    }

    @Test
    void testDeleteWithoutTheInstructorDoesNothing() throws Exception {
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.empty());

        service.delete(DELETION);

        verifyNoInteractions(apiClient);
    }

    @Test
    void testDeleteRethrowsAnLmsFailureSoItsTriedAgain() throws Exception {
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenReturn(Optional.of(lmsAssignment));
        doThrow(new IOException("Read timed out")).when(apiClient).deleteAssignmentInLms(lmsAssignment, "course-1", instructor);

        assertThrows(IOException.class, () -> service.delete(DELETION));
    }

    @Test
    void testDeleteOnlyLogsAFailureTryingAgainCantFix() throws Exception {
        when(ltiUserRepository.findById(7L)).thenReturn(Optional.of(instructor));
        when(apiClient.listAssignment(instructor, "course-1", "42")).thenThrow(new TerracottaConnectorException("no connector"));

        assertDoesNotThrow(() -> service.delete(DELETION));
    }

}
