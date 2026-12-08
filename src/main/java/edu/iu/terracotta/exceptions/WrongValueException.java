package edu.iu.terracotta.exceptions;

public class WrongValueException extends Exception {
    private static final long serialVersionUID = 1L;

    public WrongValueException(String message) {
        super(message);
    }
}
