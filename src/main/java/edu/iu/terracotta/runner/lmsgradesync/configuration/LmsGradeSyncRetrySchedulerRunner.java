package edu.iu.terracotta.runner.lmsgradesync.configuration;

import java.io.IOException;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import com.github.kagkarlsson.scheduler.task.FailureHandler;
import com.github.kagkarlsson.scheduler.task.Task;
import com.github.kagkarlsson.scheduler.task.TaskDescriptor;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.runner.lmsgradesync.model.LmsGradeSyncRetry;
import lombok.extern.slf4j.Slf4j;

/**
 * The task that sends a grade to the LMS again after a send failed on the connection. Each
 * failed attempt waits longer before the next: with the defaults, the grade is sent again about
 * 1, 2, 7 and 32 minutes after the first failure, then given up on and logged.
 */
@Slf4j
@Configuration
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsGradeSyncRetrySchedulerRunner {

    public static final String TASK_NAME = "lms_grade_sync_retry";
    public static final TaskDescriptor<LmsGradeSyncRetry> LMS_GRADE_SYNC_RETRY_TASK = TaskDescriptor.of(TASK_NAME, LmsGradeSyncRetry.class);

    // retries after the first one (scheduled LmsGradeSyncRetrySchedulerServiceImpl's delay after
    // the failed send), each waiting the backoff times the rate to the power of earlier failures
    @Value("${lms.grade.sync.retry.max.retries:3}")
    private int maxRetries;

    @Value("${lms.grade.sync.retry.backoff.minutes:1}")
    private int backoffMinutes;

    @Value("${lms.grade.sync.retry.backoff.rate:5}")
    private double backoffRate;

    @Bean
    Task<LmsGradeSyncRetry> lmsGradeSyncRetryTask(@Lazy LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService) {
        return Tasks.oneTime(LMS_GRADE_SYNC_RETRY_TASK)
            .onFailure(
                new FailureHandler.MaxRetriesFailureHandler<>(
                    maxRetries,
                    new FailureHandler.ExponentialBackoffFailureHandler<>(Duration.ofMinutes(backoffMinutes), backoffRate),
                    (executionComplete, executionOperations) -> {
                        LmsGradeSyncRetry retry = (LmsGradeSyncRetry) executionComplete.getExecution().taskInstance.getData();

                        log.error(
                            "Gave up sending the grade for submission ID: [{}] to the LMS after [{}] retries",
                            retry.submissionId(),
                            maxRetries,
                            executionComplete.getCause().orElse(null)
                        );
                    }
                )
            )
            .onDeadExecutionRevive()
            .execute((instance, ctx) -> {
                try {
                    lmsGradeSyncRetrySchedulerService.retry(instance.getData());
                } catch (ConnectionException | IOException e) {
                    // fails the execution, so the failure handler above schedules the next try
                    throw new IllegalStateException(e.getMessage(), e);
                }
            });
    }

}
