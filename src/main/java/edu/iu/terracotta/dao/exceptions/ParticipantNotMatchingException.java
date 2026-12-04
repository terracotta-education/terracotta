package edu.iu.terracotta.dao.exceptions;

public class ParticipantNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public ParticipantNotMatchingException(String message) {
        super(message);
    }
}
