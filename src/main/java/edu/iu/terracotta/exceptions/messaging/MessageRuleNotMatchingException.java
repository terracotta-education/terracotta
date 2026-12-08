package edu.iu.terracotta.exceptions.messaging;

public class MessageRuleNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public MessageRuleNotMatchingException(String message) {
        super(message);
    }

}
