package edu.iu.terracotta.service.app.async.impl;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import edu.iu.terracotta.runner.lmsgradesync.LmsGradeSyncRetrySchedulerService;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * Sends a student's grade for an assessment once for a burst of changes to it, instead of once per
 * request. Saving one student on the grading page updates all of their attempts and then reports
 * each attempt, and every one of those requests queued its own send: three sends of the same grade
 * for a student with two attempts. The LMS keeps one grade per student per assignment, worked out
 * across their attempts, so the sends were the same score, and they raced each other in no fixed
 * order with different attempts' details.
 *
 * A grade is sent quiet.milliseconds after the last change to that student's grade, and at most
 * max.wait.milliseconds after the first, on the app's async pool. It's kept per app instance: two
 * changes handled by different instances are still sent twice, which is harmless.
 */
@Slf4j
@Component
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsGradeSyncCoalescer {

    private final LmsGradeSyncSender lmsGradeSyncSender;
    private final LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService;
    private final Executor taskExecutor;
    private final long quietMillis;
    private final long maxWaitMillis;
    private final Map<Key, Pending> pending = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "lms-grade-sync-timer");
        thread.setDaemon(true);

        return thread;
    });

    public LmsGradeSyncCoalescer(
            LmsGradeSyncSender lmsGradeSyncSender,
            LmsGradeSyncRetrySchedulerService lmsGradeSyncRetrySchedulerService,
            // the app's @Async pool, not the scheduler's (also an Executor)
            @Qualifier("taskExecutor") Executor taskExecutor,
            @Value("${lms.grade.sync.quiet.milliseconds:2000}") long quietMillis,
            @Value("${lms.grade.sync.max.wait.milliseconds:10000}") long maxWaitMillis) {
        this.lmsGradeSyncSender = lmsGradeSyncSender;
        this.lmsGradeSyncRetrySchedulerService = lmsGradeSyncRetrySchedulerService;
        this.taskExecutor = taskExecutor;
        this.quietMillis = Math.max(0, quietMillis);
        this.maxWaitMillis = Math.max(this.quietMillis, maxWaitMillis);
    }

    public void queue(LmsGradeSyncEvent.Grade grade, boolean student) {
        Key key = new Key(grade.participantId(), grade.assessmentId());

        // compute runs one at a time per key, and so does the remove in send: a change either joins
        // the pending send before it's taken, or starts a new one after
        pending.compute(key, (k, existing) -> {
            long now = System.currentTimeMillis();
            Pending next = existing != null ? existing : new Pending(now);

            if (next.timer != null) {
                next.timer.cancel(false);
            }

            next.submissionId = grade.submissionId();
            // a student's own submission among them sends the LMS extensions for one
            next.student |= student;
            long delay = Math.min(quietMillis, Math.max(0, next.firstQueuedAt + maxWaitMillis - now));
            next.timer = timer.schedule(() -> sendLater(k, next), delay, TimeUnit.MILLISECONDS);

            return next;
        });
    }

    private void sendLater(Key key, Pending sending) {
        // only if it's still the pending send: a timer that was cancelled too late to stop finds a
        // send that was already taken
        if (!pending.remove(key, sending)) {
            return;
        }

        taskExecutor.execute(() -> send(sending.submissionId, sending.student));
    }

    private void send(long submissionId, boolean student) {
        try {
            // deepcode ignore Ssrf: grades go to the AGS line item and token endpoints of the platform, which come from the stored PlatformDeployment and the verified LTI launch claims, never from this request
            lmsGradeSyncSender.send(submissionId, student);
        } catch (ConnectionException | IOException e) {
            // e.g. the LMS took too long to answer: send it again later
            log.error("Couldn't send the grade for submission ID: [{}] to the LMS, will retry", submissionId, e);
            lmsGradeSyncRetrySchedulerService.schedule(submissionId, student);
        } catch (RuntimeException e) {
            log.error("Couldn't send the grade for submission ID: [{}] to the LMS", submissionId, e);
        }
    }

    // grades still waiting at shutdown are sent now, rather than lost with the timer
    @PreDestroy
    public void sendPendingNow() {
        timer.shutdownNow();

        for (Map.Entry<Key, Pending> entry : pending.entrySet()) {
            if (pending.remove(entry.getKey(), entry.getValue())) {
                send(entry.getValue().submissionId, entry.getValue().student);
            }
        }
    }

    private record Key(long participantId, long assessmentId) {
    }

    private static final class Pending {

        private final long firstQueuedAt;
        private volatile long submissionId;
        private volatile boolean student;
        private ScheduledFuture<?> timer;

        private Pending(long firstQueuedAt) {
            this.firstQueuedAt = firstQueuedAt;
        }

    }

}
