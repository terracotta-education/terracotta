package edu.iu.terracotta.exceptions.messaging;

public class MessageSendEmailException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageSendEmailException(String message, Throwable e) {
        super(message, e);
    }

}
