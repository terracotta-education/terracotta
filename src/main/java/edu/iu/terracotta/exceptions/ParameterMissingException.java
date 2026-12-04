package edu.iu.terracotta.exceptions;

public class ParameterMissingException extends Exception {
    private static final long serialVersionUID = 1L;

    public ParameterMissingException(String message) {
        super(message);
    }
}
