package edu.iu.terracotta.exceptions;

public class ExperimentImportException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ExperimentImportException(String message) {
        super(message);
    }

    public ExperimentImportException(String message, Throwable cause) {
        super(message, cause);
    }

}
