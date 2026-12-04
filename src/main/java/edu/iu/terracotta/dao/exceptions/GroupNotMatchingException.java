package edu.iu.terracotta.dao.exceptions;

public class GroupNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public GroupNotMatchingException(String message) {
        super(message);
    }
}
