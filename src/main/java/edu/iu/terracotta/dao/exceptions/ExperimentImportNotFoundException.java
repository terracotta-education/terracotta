package edu.iu.terracotta.dao.exceptions;

public class ExperimentImportNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentImportNotFoundException(String message) {
        super(message);
    }

    public ExperimentImportNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }

}
