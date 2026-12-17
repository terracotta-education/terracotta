package edu.iu.terracotta.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.github.kagkarlsson.scheduler.boot.config.DbSchedulerOverrides;
import com.github.kagkarlsson.scheduler.serializer.Jackson3Serializer;

@Configuration
public class DbSchedulerConfiguration {

    /**
     * Stores task data as JSON. Without this, db-scheduler uses Java serialization, whose binary
     * bytes the scheduled_tasks.task_data column (TEXT) rejects, so a task with data couldn't be
     * queued.
     */
    @Bean
    public DbSchedulerOverrides dbSchedulerOverrides() {
        return DbSchedulerOverrides.builder()
            .serializer(new Jackson3Serializer())
            .build();
    }

}
