package edu.iu.terracotta.service.app.async;

import java.util.List;

import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

/**
 * Deletes LMS assignments in the background, once the transaction that deleted their experiment
 * commits, so the instructor deleting an experiment doesn't wait on the LMS one assignment at a
 * time, and nothing is deleted in the LMS when the Terracotta delete fails.
 */
public interface LmsAssignmentDeletionAsyncService {

    void deleteLater(List<LmsAssignmentDeletion> deletions);

}
