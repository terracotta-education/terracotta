package edu.iu.terracotta.exceptions;

public class ParticipantAlreadyStartedException extends Exception {
    private static final long serialVersionUID = 1L;

    public ParticipantAlreadyStartedException(String message) {
        super(message);
    }

    public ParticipantAlreadyStartedException(String message, Throwable cause) {
        super(message, cause);
    }
}
