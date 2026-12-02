package edu.iu.terracotta.service.app.async.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class LmsGradeSyncEventListener {

    private final LmsGradeSyncCoalescer lmsGradeSyncCoalescer;

    // AFTER_COMMIT: grades a rolled back transaction saved aren't sent. fallbackExecution: a
    // grade saved outside a transaction (the repository's own save already committed it) is
    // still sent. Not @Async: it only queues each grade, and LmsGradeSyncCoalescer sends them on
    // the async pool
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(LmsGradeSyncEvent event) {
        for (LmsGradeSyncEvent.Grade grade : event.grades()) {
            lmsGradeSyncCoalescer.queue(grade, event.student());
        }
    }

}
