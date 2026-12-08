package edu.iu.terracotta.exceptions;

public class ExperimentLockedException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentLockedException(String message) {
        super(message);
    }

}
