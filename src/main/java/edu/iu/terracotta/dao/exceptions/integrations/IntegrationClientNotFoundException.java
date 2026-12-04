package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationClientNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationClientNotFoundException(String message) {
        super(message);
    }

}
