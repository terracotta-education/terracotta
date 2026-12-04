package edu.iu.terracotta.exceptions.messaging;

public class MessageConfigurationNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageConfigurationNotMatchingException(String message) {
        super(message);
    }

}
