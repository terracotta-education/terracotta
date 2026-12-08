package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationOwnerNotMatchingException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationOwnerNotMatchingException(String message) {
        super(message);
    }

}
