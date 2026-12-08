package edu.iu.terracotta.exceptions.messaging;

public class MessageOwnerNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageOwnerNotMatchingException(String message) {
        super(message);
    }

}
