package edu.iu.terracotta.exceptions;

public class BadTokenException extends Exception {
    private static final long serialVersionUID = 1L;

    public BadTokenException(String message) {
        super(message);
    }
}
