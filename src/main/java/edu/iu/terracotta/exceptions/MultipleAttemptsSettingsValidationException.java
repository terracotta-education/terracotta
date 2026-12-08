package edu.iu.terracotta.exceptions;

public class MultipleAttemptsSettingsValidationException extends Exception {
    private static final long serialVersionUID = 1L;

    public MultipleAttemptsSettingsValidationException(String message) {
        super(message);
    }
}
