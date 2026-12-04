package edu.iu.terracotta.exceptions;

public class ExperimentConditionLimitReachedException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentConditionLimitReachedException(String message) {
        super(message);
    }
}
