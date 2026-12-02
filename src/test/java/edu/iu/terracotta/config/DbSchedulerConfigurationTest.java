package edu.iu.terracotta.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.serializer.Serializer;

import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

class DbSchedulerConfigurationTest {

    // the task_data column is TEXT: the stored data must be text. Java serialization's binary
    // bytes were rejected ("Incorrect string value: '\xAC\xED...'"), and no delete could be queued
    @Test
    void testStoresTaskDataAsJsonText() throws CharacterCodingException {
        Serializer serializer = new DbSchedulerConfiguration().dbSchedulerCustomizer().serializer().orElseThrow();

        byte[] stored = serializer.serialize(new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", "{\"a\":1}"));
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(stored)).toString();

        assertEquals(
            "{\"instructorUserId\":7,\"lmsCourseId\":\"course-1\",\"lmsAssignmentId\":\"42\",\"title\":\"Week 1\",\"metadata\":\"{\\\"a\\\":1}\"}",
            text
        );
    }

}
