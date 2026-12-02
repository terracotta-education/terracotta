package edu.iu.terracotta.runner.lmsassignmentdelete.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.serializer.Serializer;

import edu.iu.terracotta.config.DbSchedulerConfiguration;

class LmsAssignmentDeletionTest {

    // the serializer the app stores task data with
    @Test
    void testSurvivesTheAppsSerializer() {
        Serializer serializer = new DbSchedulerConfiguration().dbSchedulerCustomizer().serializer().orElseThrow();
        LmsAssignmentDeletion deletion = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}");

        assertEquals(deletion, serializer.deserialize(LmsAssignmentDeletion.class, serializer.serialize(deletion)));
    }

    @Test
    void testTaskInstanceIdNamesTheUserCourseAndAssignment() {
        assertEquals("7-course-1-42", new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", null).taskInstanceId());
    }

}
