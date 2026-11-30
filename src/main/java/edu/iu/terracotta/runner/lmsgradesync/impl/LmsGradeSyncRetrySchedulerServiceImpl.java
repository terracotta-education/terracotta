package edu.iu.terracotta.runner.lmsgradesync.impl;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.github.kagkarlsson.scheduler.SchedulerClient;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.runner.lmsgradesync.configuration.LmsGradeSyncRetrySchedulerRunner;
import edu.iu.terracotta.runner.lmsgradesync.model.LmsGradeSyncRetry;
import edu.iu.terracotta.service.app.SubmissionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsGradeSyncRetrySchedulerServiceImpl implements LmsGradeSyncRetrySchedulerService {

    private final ObjectProvider<SchedulerClient> schedulerClient;
    private final SubmissionRepository submissionRepository;
    private final SubmissionService submissionService;

    @Value("${lms.grade.sync.retry.enabled:true}")
    private boolean enabled;

    @Value("${lms.grade.sync.retry.delay.minutes:1}")
    private int delayMinutes;

    @Override
    public void schedule(long submissionId, boolean student) {
        SchedulerClient client = schedulerClient.getIfAvailable();

        if (!enabled || client == null) {
            log.warn("Not retrying the grade for submission ID: [{}]: LMS grade sync retries are off, or db-scheduler isn't running", submissionId);

            return;
        }

        boolean scheduled = client.scheduleIfNotExists(
            LmsGradeSyncRetrySchedulerRunner.LMS_GRADE_SYNC_RETRY_TASK
                .instance(String.valueOf(submissionId))
                .data(new LmsGradeSyncRetry(submissionId, student))
                .scheduledTo(Instant.now().plus(delayMinutes, ChronoUnit.MINUTES))
        );

        if (scheduled) {
            log.info("Will send the grade for submission ID: [{}] to the LMS again in [{}] minute(s)", submissionId, delayMinutes);
        }
    }

    @Override
    @Transactional
    public void retry(LmsGradeSyncRetry retry) throws ConnectionException, IOException {
        Submission submission = submissionRepository.findBySubmissionId(retry.submissionId());

        if (submission == null) {
            log.warn("Not sending a grade to the LMS for submission ID: [{}]: the submission no longer exists", retry.submissionId());

            return;
        }

        try {
            // deepcode ignore Ssrf: grades go to the AGS line item and token endpoints of the platform, which come from the stored PlatformDeployment and the verified LTI launch claims, never from this request
            submissionService.sendSubmissionGradeToLmsWithLti(submission, retry.student());
            log.info("Sent the grade for submission ID: [{}] to the LMS on a retry", retry.submissionId());
        } catch (ConnectionException | IOException e) {
            // the connection failed again: the task tries again later
            log.warn("Sending the grade for submission ID: [{}] to the LMS failed again: {}", retry.submissionId(), e.getMessage());

            throw e;
        } catch (Exception e) {
            // e.g. the assignment isn't linked to an LMS assignment any more: trying again won't help
            log.error("Not retrying the grade for submission ID: [{}]: it can't be sent to the LMS", retry.submissionId(), e);
        }
    }

}
