package edu.iu.terracotta.dao.exceptions.integrations;

public class IntegrationTokenAlreadyRedeemedException extends Exception {
    private static final long serialVersionUID = 1L;

    public IntegrationTokenAlreadyRedeemedException(String message, Throwable e) {
        super(message, e);
    }

    public IntegrationTokenAlreadyRedeemedException(String message) {
        super(message);
    }

}
