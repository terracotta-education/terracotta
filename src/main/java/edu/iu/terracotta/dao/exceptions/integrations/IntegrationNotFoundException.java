package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationNotFoundException(String message) {
        super(message);
    }

}
