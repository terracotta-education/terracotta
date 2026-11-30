package edu.iu.terracotta.runner.lmsgradesync.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.Jackson3Serializer;

class LmsGradeSyncRetryTest {

    // db-scheduler stores a task's data with this serializer, and reads it back when it runs
    @Test
    void testSurvivesTheSchedulersSerializer() {
        Jackson3Serializer serializer = new Jackson3Serializer();
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);

        assertEquals(retry, serializer.deserialize(LmsGradeSyncRetry.class, serializer.serialize(retry)));
    }

}
