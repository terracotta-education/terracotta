package edu.iu.terracotta.dao.exceptions;

public class ExperimentNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentNotMatchingException(String message) {
        super(message);
    }
}
