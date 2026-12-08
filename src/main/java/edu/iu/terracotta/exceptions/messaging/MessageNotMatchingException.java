package edu.iu.terracotta.exceptions.messaging;

public class MessageNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageNotMatchingException(String message) {
        super(message);
    }

}
