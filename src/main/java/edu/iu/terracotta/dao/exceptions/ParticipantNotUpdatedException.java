package edu.iu.terracotta.dao.exceptions;

public class ParticipantNotUpdatedException extends Exception {
    private static final long serialVersionUID = 1L;

    public ParticipantNotUpdatedException(String message) {
        super(message);
    }
}
