package edu.iu.terracotta.runner.lmsgradesync.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.github.kagkarlsson.scheduler.serializer.Serializer;

import edu.iu.terracotta.config.DbSchedulerConfiguration;

class LmsGradeSyncRetryTest {

    // the serializer the app stores task data with
    @Test
    void testSurvivesTheAppsSerializer() {
        Serializer serializer = new DbSchedulerConfiguration().dbSchedulerCustomizer().serializer().orElseThrow();
        LmsGradeSyncRetry retry = new LmsGradeSyncRetry(42L, true);

        assertEquals(retry, serializer.deserialize(LmsGradeSyncRetry.class, serializer.serialize(retry)));
    }

}
