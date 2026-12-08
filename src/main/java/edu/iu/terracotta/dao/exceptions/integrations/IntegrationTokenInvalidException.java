package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationTokenInvalidException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationTokenInvalidException(String message, Throwable e) {
        super(message, e);
    }

    public IntegrationTokenInvalidException(String message) {
        super(message);
    }

}
