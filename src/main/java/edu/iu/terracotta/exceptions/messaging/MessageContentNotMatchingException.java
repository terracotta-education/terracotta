package edu.iu.terracotta.exceptions.messaging;

public class MessageContentNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageContentNotMatchingException(String message) {
        super(message);
    }

}
