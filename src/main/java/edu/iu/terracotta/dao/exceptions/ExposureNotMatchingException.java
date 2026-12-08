package edu.iu.terracotta.dao.exceptions;

public class ExposureNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public ExposureNotMatchingException(String message) {
        super(message);
    }
}
