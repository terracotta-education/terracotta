package edu.iu.terracotta.exceptions;

public class InvalidUserException extends Exception{
    private static final long serialVersionUID = 1L;

    public InvalidUserException(String message) { super(message); }
}
