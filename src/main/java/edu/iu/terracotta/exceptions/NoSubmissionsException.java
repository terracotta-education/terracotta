package edu.iu.terracotta.exceptions;

public class NoSubmissionsException extends Exception{
    private static final long serialVersionUID = 1L;

    public NoSubmissionsException(String message) {
        super(message);
    }

}
