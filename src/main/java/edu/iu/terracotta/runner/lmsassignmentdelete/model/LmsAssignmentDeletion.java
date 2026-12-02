package edu.iu.terracotta.runner.lmsassignmentdelete.model;

/**
 * An LMS assignment to delete after its Terracotta experiment was deleted. Everything the LMS
 * call needs is copied here, since the Terracotta rows are gone by the time it runs. Stored as
 * the delete task's data, as JSON (see DbSchedulerConfiguration).
 *
 * @param instructorUserId the LtiUserEntity whose LMS access deletes it
 * @param lmsCourseId the LMS course it's in
 * @param lmsAssignmentId its ID in the LMS
 * @param title for the log
 * @param metadata the LMS metadata Terracotta kept for it (Brightspace needs it to delete)
 */
public record LmsAssignmentDeletion(long instructorUserId, String lmsCourseId, String lmsAssignmentId, String title, String metadata) {

    // one delete task per assignment, so deleting the experiment twice queues it once
    public String taskInstanceId() {
        return String.format("%d-%s-%s", instructorUserId, lmsCourseId, lmsAssignmentId);
    }

}
