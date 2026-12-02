package edu.iu.terracotta.runner.lmsassignmentdelete.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.github.kagkarlsson.scheduler.task.AbstractTask;
import com.github.kagkarlsson.scheduler.task.Execution;
import com.github.kagkarlsson.scheduler.task.ExecutionComplete;
import com.github.kagkarlsson.scheduler.task.ExecutionContext;
import com.github.kagkarlsson.scheduler.task.ExecutionOperations;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

@ExtendWith(MockitoExtension.class)
class LmsAssignmentDeletionSchedulerRunnerTest {

    private static final LmsAssignmentDeletion DELETION = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", null);

    @Mock private LmsAssignmentDeletionSchedulerService lmsAssignmentDeletionSchedulerService;

    private LmsAssignmentDeletionSchedulerRunner runner;

    @BeforeEach
    void beforeEach() {
        runner = new LmsAssignmentDeletionSchedulerRunner();
        ReflectionTestUtils.setField(runner, "maxRetries", 3);
        ReflectionTestUtils.setField(runner, "backoffMinutes", 1);
        ReflectionTestUtils.setField(runner, "backoffRate", 5.0);
    }

    private static TaskInstance<LmsAssignmentDeletion> instance() {
        return new TaskInstance<>(LmsAssignmentDeletionSchedulerRunner.TASK_NAME, DELETION.taskInstanceId(), DELETION);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testTaskDeletesTheAssignment() throws Exception {
        OneTimeTask<LmsAssignmentDeletion> task = (OneTimeTask<LmsAssignmentDeletion>) runner.lmsAssignmentDeleteTask(lmsAssignmentDeletionSchedulerService);

        assertEquals(LmsAssignmentDeletionSchedulerRunner.TASK_NAME, task.getName());
        task.executeOnce(instance(), mock(ExecutionContext.class));

        verify(lmsAssignmentDeletionSchedulerService).delete(DELETION);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testTaskFailsWhenTheLmsFails() throws Exception {
        OneTimeTask<LmsAssignmentDeletion> task = (OneTimeTask<LmsAssignmentDeletion>) runner.lmsAssignmentDeleteTask(lmsAssignmentDeletionSchedulerService);
        doThrow(new ApiException("down")).when(lmsAssignmentDeletionSchedulerService).delete(DELETION);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> task.executeOnce(instance(), mock(ExecutionContext.class)));

        assertInstanceOf(ApiException.class, thrown.getCause());
    }

    private static ExecutionComplete failedTry(int consecutiveFailures, Instant done) {
        Execution execution = new Execution(done, instance(), true, "test", null, null, consecutiveFailures, null, 1);

        return ExecutionComplete.failure(execution, done, done, new IllegalStateException("down"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testEachFailedTryWaitsLongerThenGivesUp() {
        AbstractTask<LmsAssignmentDeletion> task = (AbstractTask<LmsAssignmentDeletion>) runner.lmsAssignmentDeleteTask(lmsAssignmentDeletionSchedulerService);
        Instant done = Instant.parse("2026-11-30T12:00:00Z");

        for (int[] failuresAndMinutes : new int[][] {{0, 1}, {1, 5}, {2, 25}}) {
            ExecutionOperations<LmsAssignmentDeletion> operations = mock(ExecutionOperations.class);
            ExecutionComplete complete = failedTry(failuresAndMinutes[0], done);

            task.getFailureHandler().onFailure(complete, operations);

            verify(operations).reschedule(complete, done.plus(Duration.ofMinutes(failuresAndMinutes[1])));
        }

        ExecutionOperations<LmsAssignmentDeletion> operations = mock(ExecutionOperations.class);
        task.getFailureHandler().onFailure(failedTry(3, done), operations);

        verify(operations).stop();
        verify(operations, never()).reschedule(any(), any());
    }

}
