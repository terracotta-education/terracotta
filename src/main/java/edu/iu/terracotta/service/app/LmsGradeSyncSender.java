package edu.iu.terracotta.service.app;

import java.io.IOException;

import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;

/**
 * Sends one submission's current grade to the LMS, in its own transaction. Used in the
 * background by LmsGradeSyncEventListener and by the retry task.
 */
public interface LmsGradeSyncSender {

    /**
     * Sends the grade as it is now. Throws when the connection to the LMS fails, which trying
     * again later can fix; any other failure (the submission is gone, the assignment isn't linked
     * to the LMS) can't be, and is only logged.
     */
    void send(long submissionId, boolean student) throws ConnectionException, IOException;

}
