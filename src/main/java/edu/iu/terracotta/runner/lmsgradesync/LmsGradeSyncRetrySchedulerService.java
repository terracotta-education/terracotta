package edu.iu.terracotta.runner.lmsgradesync;

import java.io.IOException;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.runner.lmsgradesync.model.LmsGradeSyncRetry;

/**
 * Sends a submission's grade to the LMS again after a send failed on the connection, such as
 * the LMS taking too long to answer. Retries run as a db-scheduler task, so they survive a
 * restart, and back off between attempts (see LmsGradeSyncRetrySchedulerRunner).
 */
public interface LmsGradeSyncRetrySchedulerService {

    /**
     * Queues the grade to be sent again. A grade already waiting for the same submission isn't
     * queued twice: the retry sends whatever the grade is by then.
     */
    void schedule(long submissionId, boolean student);

    /**
     * Sends the grade again. Throws when it fails on the connection again, so the task tries
     * once more later; any other failure can't be fixed by trying again and is only logged.
     */
    void retry(LmsGradeSyncRetry retry) throws ConnectionException, IOException;

}
