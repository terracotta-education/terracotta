package edu.iu.terracotta.runner.lmsassignmentdelete;

import java.io.IOException;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

/**
 * Deletes a deleted experiment's assignments in the LMS, in the background. Each runs as a
 * db-scheduler task, so it survives a restart and is tried again when the LMS fails (see
 * LmsAssignmentDeletionSchedulerRunner).
 */
public interface LmsAssignmentDeletionSchedulerService {

    /**
     * Queues the delete. Without db-scheduler, or with the task turned off, it's done right away
     * instead, once.
     */
    void schedule(LmsAssignmentDeletion deletion);

    /**
     * Deletes the assignment in the LMS. An assignment already gone counts as done. Throws when
     * the LMS call fails, so the task tries again later; a failure that can't be fixed by trying
     * again (the instructor's user is gone, no connector for the LMS) is only logged.
     */
    void delete(LmsAssignmentDeletion deletion) throws ApiException, IOException;

}
