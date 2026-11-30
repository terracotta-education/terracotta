package edu.iu.terracotta.service.app.async;

import java.util.Collection;

import edu.iu.terracotta.dao.entity.Submission;

/**
 * Sends grades to the LMS in the background, once the transaction that saved them commits, so
 * a slow or unreachable LMS never holds up or fails the request that changed the grade. A send
 * that fails on the connection is tried again later (see LmsGradeSyncRetrySchedulerService).
 */
public interface LmsGradeSyncAsyncService {

    void sendLater(Submission submission, boolean student);

    void sendLater(Collection<Submission> submissions, boolean student);

}
