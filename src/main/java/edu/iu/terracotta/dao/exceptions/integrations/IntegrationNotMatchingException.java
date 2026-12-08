package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationNotMatchingException(String message) {
        super(message);
    }

}
