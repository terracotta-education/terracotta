package edu.iu.terracotta.runner.lmsassignmentdelete.configuration;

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

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;
import lombok.extern.slf4j.Slf4j;

/**
 * The task that deletes a deleted experiment's assignment in the LMS. A failed delete is tried
 * again, waiting longer each time: with the defaults, about 1, 6 and 31 minutes after the first
 * try, then it's given up on and logged.
 */
@Slf4j
@Configuration
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsAssignmentDeletionSchedulerRunner {

    public static final String TASK_NAME = "lms_assignment_delete";
    public static final TaskDescriptor<LmsAssignmentDeletion> LMS_ASSIGNMENT_DELETE_TASK = TaskDescriptor.of(TASK_NAME, LmsAssignmentDeletion.class);

    @Value("${lms.assignment.delete.retry.max.retries:3}")
    private int maxRetries;

    @Value("${lms.assignment.delete.retry.backoff.minutes:1}")
    private int backoffMinutes;

    @Value("${lms.assignment.delete.retry.backoff.rate:5}")
    private double backoffRate;

    @Bean
    Task<LmsAssignmentDeletion> lmsAssignmentDeleteTask(@Lazy LmsAssignmentDeletionSchedulerService lmsAssignmentDeletionSchedulerService) {
        return Tasks.oneTime(LMS_ASSIGNMENT_DELETE_TASK)
            .onFailure(
                new FailureHandler.MaxRetriesFailureHandler<>(
                    maxRetries,
                    new FailureHandler.ExponentialBackoffFailureHandler<>(Duration.ofMinutes(backoffMinutes), backoffRate),
                    (executionComplete, executionOperations) -> {
                        LmsAssignmentDeletion deletion = (LmsAssignmentDeletion) executionComplete.getExecution().taskInstance.getData();

                        log.error(
                            "Gave up deleting the assignment [{}] (LMS ID: [{}]) in LMS course [{}] after [{}] retries",
                            deletion.title(),
                            deletion.lmsAssignmentId(),
                            deletion.lmsCourseId(),
                            maxRetries,
                            executionComplete.getCause().orElse(null)
                        );
                    }
                )
            )
            .onDeadExecutionRevive()
            .execute((instance, ctx) -> {
                try {
                    lmsAssignmentDeletionSchedulerService.delete(instance.getData());
                } catch (ApiException | IOException e) {
                    // fails the execution, so the failure handler above schedules the next try
                    throw new IllegalStateException(e.getMessage(), e);
                }
            });
    }

}
