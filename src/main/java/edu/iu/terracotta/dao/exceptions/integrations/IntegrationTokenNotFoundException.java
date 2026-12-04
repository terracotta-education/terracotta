package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationTokenNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationTokenNotFoundException(String message, Throwable e) {
        super(message, e);
    }

    public IntegrationTokenNotFoundException(String message) {
        super(message);
    }

}
