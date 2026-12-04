package edu.iu.terracotta.exceptions.messaging;

public class MessageSendConversationException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageSendConversationException(String message, Throwable e) {
        super(message, e);
    }

}
