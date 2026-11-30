package edu.iu.terracotta.dao.model.event;

import java.util.List;

/**
 * Grades to send to the LMS once the transaction that saved them commits, in the background
 * (see LmsGradeSyncEventListener). Only IDs, so the listener reads the committed rows itself
 * instead of entities from another thread's persistence context.
 *
 * @param submissionIds the submissions whose grades to send
 * @param student whether they're the student's own submissions, which decides the LMS
 *     extensions sent with the grade
 */
public record LmsGradeSyncEvent(List<Long> submissionIds, boolean student) {

}
