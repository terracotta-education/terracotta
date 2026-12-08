package edu.iu.terracotta.runner.lmsgradesync.configuration;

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
import com.github.kagkarlsson.scheduler.task.Task;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.runner.lmsgradesync.model.LmsGradeSyncRetry;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncRetrySchedulerRunnerTest {

    @Mock private LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;

    private LmsGradeSyncRetrySchedulerRunner runner;

    @BeforeEach
    void beforeEach() {
        runner = new LmsGradeSyncRetrySchedulerRunner();
        ReflectionTestUtils.setField(runner, "maxRetries", 3);
        ReflectionTestUtils.setField(runner, "backoffMinutes", 1);
        ReflectionTestUtils.setField(runner, "backoffRate", 5.0);
    }

    @Test
    void testTaskSendsTheGradeAgain() throws Exception {
        Task<LmsGradeSyncRetry> task = runner.lmsGradeSyncRetryTask(lmsGradeSyncRetrySchedulerService);
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);

        assertEquals(LmsGradeSyncRetrySchedulerRunner.TASK_NAME, task.getName());
        ((OneTimeTask<LmsGradeSyncRetry>) task).executeOnce(new TaskInstance<>(LmsGradeSyncRetrySchedulerRunner.TASK_NAME, "42", retry), mock(ExecutionContext.class));

        verify(lmsGradeSyncRetrySchedulerService).retry(retry);
    }

    @Test
    void testTaskFailsWhenTheConnectionFailsAgain() throws Exception {
        Task<LmsGradeSyncRetry> task = runner.lmsGradeSyncRetryTask(lmsGradeSyncRetrySchedulerService);
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);
        ConnectionException cause = new ConnectionException("Read timed out");
        doThrow(cause).when(lmsGradeSyncRetrySchedulerService).retry(retry);

        IllegalStateException thrown = assertThrows(
            IllegalStateException.class,
            () -> ((OneTimeTask<LmsGradeSyncRetry>) task).executeOnce(new TaskInstance<>(LmsGradeSyncRetrySchedulerRunner.TASK_NAME, "42", retry), mock(ExecutionContext.class))
        );

        assertInstanceOf(ConnectionException.class, thrown.getCause());
    }

    // the failed send itself was attempt 0; these are the scheduled tries after it
    private static ExecutionComplete failedTry(int consecutiveFailures, Instant done) {
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);
        Execution execution = new Execution(
            done,
            new TaskInstance<>(LmsGradeSyncRetrySchedulerRunner.TASK_NAME, "42", retry),
            true,
            "test",
            null,
            null,
            consecutiveFailures,
            null,
            1
        );

        return ExecutionComplete.failure(execution, done, done, new IllegalStateException("Read timed out"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testEachFailedTryWaitsLongerBeforeTheNext() {
        AbstractTask<LmsGradeSyncRetry> task = (AbstractTask<LmsGradeSyncRetry>) runner.lmsGradeSyncRetryTask(lmsGradeSyncRetrySchedulerService);
        Instant done = Instant.parse("2026-11-30T12:00:00Z");

        for (int[] failuresAndMinutes : new int[][] {{0, 1}, {1, 5}, {2, 25}}) {
            ExecutionOperations<LmsGradeSyncRetry> operations = mock(ExecutionOperations.class);
            ExecutionComplete complete = failedTry(failuresAndMinutes[0], done);

            task.getFailureHandler().onFailure(complete, operations);

            verify(operations).reschedule(complete, done.plus(Duration.ofMinutes(failuresAndMinutes[1])));
            verify(operations, never()).remove();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void testGivesUpAfterTheLastRetry() {
        AbstractTask<LmsGradeSyncRetry> task = (AbstractTask<LmsGradeSyncRetry>) runner.lmsGradeSyncRetryTask(lmsGradeSyncRetrySchedulerService);
        ExecutionOperations<LmsGradeSyncRetry> operations = mock(ExecutionOperations.class);
        ExecutionComplete complete = failedTry(3, Instant.parse("2026-11-30T12:00:00Z"));

        task.getFailureHandler().onFailure(complete, operations);

        verify(operations).remove();
        verify(operations, never()).reschedule(any(), any());
    }

}
