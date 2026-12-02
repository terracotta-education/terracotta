package edu.iu.terracotta.config;

import java.util.Optional;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.Jackson3Serializer;
import com.github.kagkarlsson.scheduler.boot.config.DbSchedulerCustomizer;
import com.github.kagkarlsson.scheduler.serializer.Serializer;

@Configuration
public class DbSchedulerConfiguration {

    /**
     * Stores task data as JSON. Without this, db-scheduler uses Java serialization, whose binary
     * bytes the scheduled_tasks.task_data column (TEXT) rejects, so a task with data couldn't be
     * queued.
     */
    @Bean
    public DbSchedulerCustomizer dbSchedulerCustomizer() {
        Serializer serializer = new Jackson3Serializer();

        return new DbSchedulerCustomizer() {
            @Override
            public Optional<Serializer> serializer() {
                return Optional.of(serializer);
            }
        };
    }

}
