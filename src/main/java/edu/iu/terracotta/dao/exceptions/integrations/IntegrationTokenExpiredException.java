package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationTokenExpiredException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationTokenExpiredException(String message, Throwable e) {
        super(message, e);
    }

    public IntegrationTokenExpiredException(String message) {
        super(message);
    }

}
