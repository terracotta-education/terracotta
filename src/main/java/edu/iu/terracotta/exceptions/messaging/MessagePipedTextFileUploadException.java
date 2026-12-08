package edu.iu.terracotta.exceptions.messaging;

public class MessagePipedTextFileUploadException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessagePipedTextFileUploadException(String message) {
        super(message);
    }

    public MessagePipedTextFileUploadException(String message, Throwable cause) {
        super(message, cause);
    }

}
