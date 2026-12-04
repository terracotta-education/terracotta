package edu.iu.terracotta.exceptions;

public class ExceedingLimitException extends Exception{
    private static final long serialVersionUID = 1L;

    public ExceedingLimitException(String message) { super(message); }
}
