package edu.iu.terracotta.runner.lmsassignmentdelete.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.Jackson3Serializer;

class LmsAssignmentDeletionTest {

    // db-scheduler stores a task's data with this serializer, and reads it back when it runs
    @Test
    void testSurvivesTheSchedulersSerializer() {
        Jackson3Serializer serializer = new Jackson3Serializer();
        LmsAssignmentDeletion deletion = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}");

        assertEquals(deletion, serializer.deserialize(LmsAssignmentDeletion.class, serializer.serialize(deletion)));
    }

    @Test
    void testTaskInstanceIdNamesTheUserCourseAndAssignment() {
        assertEquals("7-course-1-42", new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", null).taskInstanceId());
    }

}
