package edu.iu.terracotta.connectors.generic.exceptions;

public class ConnectionException extends Exception {
    private static final long serialVersionUID = 1L;

    public ConnectionException(String message) {
        super(message);
    }
}
