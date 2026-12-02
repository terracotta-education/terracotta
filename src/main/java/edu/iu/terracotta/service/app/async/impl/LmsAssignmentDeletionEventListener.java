package edu.iu.terracotta.service.app.async.impl;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import edu.iu.terracotta.dao.model.event.LmsAssignmentDeletionEvent;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsAssignmentDeletionEventListener {

    private final LmsAssignmentDeletionSchedulerService lmsAssignmentDeletionSchedulerService;

    // AFTER_COMMIT: an experiment whose delete was rolled back keeps its LMS assignments.
    // fallbackExecution: a delete done outside a transaction (each repository call committed on
    // its own) still has them deleted
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(LmsAssignmentDeletionEvent event) {
        for (LmsAssignmentDeletion deletion : event.deletions()) {
            try {
                lmsAssignmentDeletionSchedulerService.schedule(deletion);
            } catch (RuntimeException e) {
                // one assignment's failure doesn't stop the others
                log.error("Couldn't queue deleting the assignment [{}] (LMS ID: [{}]) in the LMS", deletion.title(), deletion.lmsAssignmentId(), e);
            }
        }
    }

}
