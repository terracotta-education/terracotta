package edu.iu.terracotta.service.app.async.impl;

import java.io.IOException;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsGradeSyncEventListener {

    private final LmsGradeSyncSender lmsGradeSyncSender;
    private final LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;

    // AFTER_COMMIT: grades a rolled back transaction saved aren't sent. fallbackExecution: a
    // grade saved outside a transaction (the repository's own save already committed it) is
    // still sent
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(LmsGradeSyncEvent event) {
        for (Long submissionId : event.submissionIds()) {
            try {
                // deepcode ignore Ssrf: grades go to the AGS line item and token endpoints of the platform, which come from the stored PlatformDeployment and the verified LTI launch claims, never from this request
                lmsGradeSyncSender.send(submissionId, event.student());
            } catch (ConnectionException | IOException e) {
                // e.g. the LMS took too long to answer: send it again later
                log.error("Couldn't send the grade for submission ID: [{}] to the LMS, will retry", submissionId, e);
                lmsGradeSyncRetrySchedulerService.schedule(submissionId, event.student());
            } catch (RuntimeException e) {
                // one submission's unexpected failure doesn't stop the others
                log.error("Couldn't send the grade for submission ID: [{}] to the LMS", submissionId, e);
            }
        }
    }

}
