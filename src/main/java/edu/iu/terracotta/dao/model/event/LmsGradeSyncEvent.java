package edu.iu.terracotta.dao.model.event;

import java.util.List;

/**
 * Grades to send to the LMS once the transaction that saved them commits, in the background
 * (see LmsGradeSyncEventListener). Only IDs, so the background send reads the committed rows
 * itself instead of entities from another thread's persistence context.
 *
 * @param grades the submissions whose grades to send
 * @param student whether they're the student's own submissions, which decides the LMS
 *     extensions sent with the grade
 */
public record LmsGradeSyncEvent(List<Grade> grades, boolean student) {

    /**
     * One submission's grade. The participant and assessment say whose grade it is: the LMS keeps
     * one grade per student per assignment, so grades for the same student and assessment are
     * sent once (see LmsGradeSyncCoalescer).
     */
    public record Grade(long submissionId, long participantId, long assessmentId) {
    }

}
