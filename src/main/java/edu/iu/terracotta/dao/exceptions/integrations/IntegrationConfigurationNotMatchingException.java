package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationConfigurationNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationConfigurationNotMatchingException(String message) {
        super(message);
    }

}
