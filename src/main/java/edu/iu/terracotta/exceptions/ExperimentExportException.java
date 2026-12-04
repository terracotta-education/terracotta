package edu.iu.terracotta.exceptions;

public class ExperimentExportException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentExportException(String message) {
        super(message);
    }

    public ExperimentExportException(String message, Throwable cause) {
        super(message, cause);
    }

}
