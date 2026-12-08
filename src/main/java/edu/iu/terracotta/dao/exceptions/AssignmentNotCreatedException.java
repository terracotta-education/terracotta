package edu.iu.terracotta.dao.exceptions;

public class AssignmentNotCreatedException extends Exception {
    private static final long serialVersionUID = 1L;

    public AssignmentNotCreatedException(String message) {
        super(message);
    }

    public AssignmentNotCreatedException(String message, Throwable cause) {
        super(message, cause);
    }

}
