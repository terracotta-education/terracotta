package edu.iu.terracotta.exceptions.export.data;

public class ExperimentDataExportException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExperimentDataExportException(String message) {
        super(message);
    }

    public ExperimentDataExportException(String message, Throwable cause) {
        super(message, cause);
    }

    public ExperimentDataExportException(Throwable cause) {
        super(cause);
    }

}
