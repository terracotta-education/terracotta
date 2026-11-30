package edu.iu.terracotta.service.app.integrations.impl;

import java.io.IOException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.service.app.SubmissionService;
import edu.iu.terracotta.service.app.integrations.IntegrationScoreAsyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class IntegrationScoreAsyncServiceImpl implements IntegrationScoreAsyncService {

    private final SubmissionRepository submissionRepository;
    private final SubmissionService submissionService;
    private final LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;

    @Async
    @Override
    @Transactional
    public void sendGradeToLms(long submissionId, boolean student) throws ApiException {
        Submission gradedSubmission = submissionRepository.findBySubmissionId(submissionId);

        try {
            // deepcode ignore Ssrf: grades go to the AGS line item and token endpoints of the platform, which come from the stored PlatformDeployment and the verified LTI launch claims, never from this request
            submissionService.sendSubmissionGradeToLmsWithLti(gradedSubmission, true);
        } catch (ConnectionException | IOException e) {
            // e.g. the LMS took too long to answer: send it again later
            log.error("Error syncing integration submission grade with the LMS, will retry. Submission ID: [{}]. Grade: [{}]", submissionId, gradedSubmission.getCalculatedGrade(), e);
            lmsGradeSyncRetrySchedulerService.schedule(submissionId, true);
        } catch (DataServiceException | ApiException | TerracottaConnectorException e) {
            log.error("Error syncing integration submission grade with the LMS. Submission ID: [{}]. Grade: [{}]", submissionId, gradedSubmission.getCalculatedGrade(), e);
        }
    }

}
