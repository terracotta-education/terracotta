package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationUrlIframeInvalidException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationUrlIframeInvalidException(String message) {
        super(message);
    }

    public IntegrationUrlIframeInvalidException(String message, Throwable cause) {
        super(message, cause);
    }

}
