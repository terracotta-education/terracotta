package edu.iu.terracotta.dao.exceptions;

public class FeatureNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public FeatureNotFoundException(String message) {
        super(message);
    }

}
