package edu.iu.terracotta.runner.lmsgradesync.model;

/**
 * A grade that couldn't be sent to the LMS, waiting to be sent again: the submission it's for,
 * and whether it was the student's own submission (which decides the LMS extensions sent with it).
 * Stored as the retry task's data, as JSON (see DbSchedulerConfiguration).
 */
public record LmsGradeSyncRetry(long submissionId, boolean student) {

}
