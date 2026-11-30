package edu.iu.terracotta.service.app.impl;

import java.io.IOException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;
import edu.iu.terracotta.service.app.SubmissionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsGradeSyncSenderImpl implements LmsGradeSyncSender {

    private final SubmissionRepository submissionRepository;
    private final SubmissionService submissionService;

    @Override
    @Transactional
    public void send(long submissionId, boolean student) throws ConnectionException, IOException {
        Submission submission = submissionRepository.findBySubmissionId(submissionId);

        if (submission == null) {
            log.warn("Not sending a grade to the LMS for submission ID: [{}]: the submission no longer exists", submissionId);

            return;
        }

        try {
            // deepcode ignore Ssrf: grades go to the AGS line item and token endpoints of the platform, which come from the stored PlatformDeployment and the verified LTI launch claims, never from this request
            submissionService.sendSubmissionGradeToLmsWithLti(submission, student);
            log.info("Sent the grade for submission ID: [{}] to the LMS", submissionId);
        } catch (DataServiceException | ApiException | TerracottaConnectorException e) {
            // e.g. the assignment isn't linked to an LMS assignment: trying again won't help
            log.error("Can't send the grade for submission ID: [{}] to the LMS", submissionId, e);
        }
    }

}
