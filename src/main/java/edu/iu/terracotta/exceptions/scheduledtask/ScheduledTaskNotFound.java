package edu.iu.terracotta.exceptions.scheduledtask;

public class ScheduledTaskNotFound extends Exception {
    private static final long serialVersionUID = 1L;

    public ScheduledTaskNotFound(String message) {
        super(message);
    }

}
