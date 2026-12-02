package edu.iu.terracotta.runner.lmsgradesync.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.Jackson3Serializer;
import com.github.kagkarlsson.scheduler.serializer.JavaSerializer;

class LmsGradeSyncRetryTest {

    // the JSON serializer, used when the app is configured with one
    @Test
    void testSurvivesTheJsonSerializer() {
        Jackson3Serializer serializer = new Jackson3Serializer();
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);

        assertEquals(retry, serializer.deserialize(LmsGradeSyncRetry.class, serializer.serialize(retry)));
    }

    // db-scheduler's default, which the app runs with: Java serialization. A record that wasn't
    // Serializable failed here when the task was queued
    @Test
    void testSurvivesTheSchedulersDefaultSerializer() {
        JavaSerializer serializer = new JavaSerializer();
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);

        assertEquals(retry, serializer.deserialize(LmsGradeSyncRetry.class, serializer.serialize(retry)));
    }

}
