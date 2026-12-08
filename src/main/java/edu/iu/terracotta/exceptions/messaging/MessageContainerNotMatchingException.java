package edu.iu.terracotta.exceptions.messaging;

public class MessageContainerNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageContainerNotMatchingException(String message) {
        super(message);
    }

}
