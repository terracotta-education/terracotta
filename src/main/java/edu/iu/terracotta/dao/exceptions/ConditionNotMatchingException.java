package edu.iu.terracotta.dao.exceptions;

public class ConditionNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public ConditionNotMatchingException(String message) {
        super(message);
    }
}
