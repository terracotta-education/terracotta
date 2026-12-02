package edu.iu.terracotta.dao.model.event;

import java.util.List;

import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

/**
 * LMS assignments to delete once the transaction that deleted their experiment commits (see
 * LmsAssignmentDeletionEventListener).
 */
public record LmsAssignmentDeletionEvent(List<LmsAssignmentDeletion> deletions) {

}
