package edu.iu.terracotta.runner.lmsgradesync.model;

import java.io.Serial;
import java.io.Serializable;

/**
 * A grade that couldn't be sent to the LMS, waiting to be sent again: the submission it's for,
 * and whether it was the student's own submission (which decides the LMS extensions sent with it).
 * Stored as the retry task's data, which db-scheduler stores with Java serialization (its default
 * here), so it must stay Serializable.
 */
public record LmsGradeSyncRetry(long submissionId, boolean student) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

}
