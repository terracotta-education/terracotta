package edu.iu.terracotta.runner.lmsassignmentdelete.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.Jackson3Serializer;
import com.github.kagkarlsson.scheduler.serializer.JavaSerializer;

class LmsAssignmentDeletionTest {

    // the JSON serializer, used when the app is configured with one
    @Test
    void testSurvivesTheJsonSerializer() {
        Jackson3Serializer serializer = new Jackson3Serializer();
        LmsAssignmentDeletion deletion = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}");

        assertEquals(deletion, serializer.deserialize(LmsAssignmentDeletion.class, serializer.serialize(deletion)));
    }

    // db-scheduler's default, which the app runs with: Java serialization. A record that wasn't
    // Serializable failed here when the task was queued
    @Test
    void testSurvivesTheSchedulersDefaultSerializer() {
        JavaSerializer serializer = new JavaSerializer();
        LmsAssignmentDeletion deletion = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}");

        assertEquals(deletion, serializer.deserialize(LmsAssignmentDeletion.class, serializer.serialize(deletion)));
    }

    @Test
    void testTaskInstanceIdNamesTheUserCourseAndAssignment() {
        assertEquals("7-course-1-42", new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", null).taskInstanceId());
    }

}
