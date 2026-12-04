package edu.iu.terracotta.exceptions.messaging;

public class MessageContainerOwnerNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageContainerOwnerNotMatchingException(String message) {
        super(message);
    }

}
