package edu.iu.terracotta.connectors.generic.exceptions;

public class LmsOAuthException extends Exception {
    private static final long serialVersionUID = 1L;

    public LmsOAuthException(String message, Throwable cause) {
        super(message, cause);
    }

    public LmsOAuthException(String message) {
        super(message);
    }

    public LmsOAuthException(Throwable cause) {
        super(cause);
    }

}
