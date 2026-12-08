package edu.iu.terracotta.exceptions;

public class MultipleChoiceLimitReachedException extends Exception{
    private static final long serialVersionUID = 1L;

    public MultipleChoiceLimitReachedException(String message) { super(message); }
}
