package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationConfigurationNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationConfigurationNotFoundException(String message) {
        super(message);
    }

}
