package edu.iu.terracotta.connectors.canvas.service.extended.impl;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.Strings;

import edu.ksu.canvas.exception.ThrottlingException;
import edu.ksu.canvas.net.RefreshingRestClient;
import edu.ksu.canvas.net.Response;
import edu.ksu.canvas.net.RestClient;
import edu.ksu.canvas.oauth.OauthToken;
import lombok.extern.slf4j.Slf4j;

/**
 * Wraps the canvas-api library's REST client to log a 403 for what it is.
 *
 * The library turns every 403 from Canvas into a ThrottlingException and logs "Canvas has
 * throttled this request", but Canvas also answers 403 when the user isn't allowed to do
 * something (for example, editing an assignment without permission to manage assignments).
 * A real rate limit is caught by the library before that, from the x-rate-limit-remaining
 * header, and thrown as a RateLimitException. log4j2.xml drops the library's misleading line,
 * and this logs Canvas's own error message in its place. The exception itself is rethrown
 * unchanged, so callers behave as before.
 */
@Slf4j
public class ForbiddenLoggingRestClient implements RestClient {

    // Canvas's message when it does rate limit with a 403 that the library's header check missed
    private static final String RATE_LIMIT_MESSAGE = "Rate Limit Exceeded";

    private final RestClient restClient;

    public ForbiddenLoggingRestClient() {
        this(new RefreshingRestClient());
    }

    public ForbiddenLoggingRestClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Response sendApiGet(OauthToken token, String url, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendApiGet(token, url, connectTimeout, readTimeout));
    }

    @Override
    public Response sendJsonPost(OauthToken token, String url, String json, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendJsonPost(token, url, json, connectTimeout, readTimeout));
    }

    @Override
    public Response sendJsonPut(OauthToken token, String url, String json, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendJsonPut(token, url, json, connectTimeout, readTimeout));
    }

    @Override
    public Response sendApiPost(OauthToken token, String url, Map<String, List<String>> postParameters, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendApiPost(token, url, postParameters, connectTimeout, readTimeout));
    }

    @Override
    public Response sendApiPostFile(OauthToken token, String url, Map<String, List<String>> postParameters, String fileParameter, String filePath, InputStream is, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendApiPostFile(token, url, postParameters, fileParameter, filePath, is, connectTimeout, readTimeout));
    }

    @Override
    public Response sendApiDelete(OauthToken token, String url, Map<String, List<String>> deleteParameters, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendApiDelete(token, url, deleteParameters, connectTimeout, readTimeout));
    }

    @Override
    public Response sendApiPut(OauthToken token, String url, Map<String, List<String>> putParameters, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendApiPut(token, url, putParameters, connectTimeout, readTimeout));
    }

    @Override
    public String sendUpload(String uploadUrl, Map<String, List<String>> params, InputStream in, String filename, int connectTimeout, int readTimeout) throws IOException {
        return logForbidden(() -> restClient.sendUpload(uploadUrl, params, in, filename, connectTimeout, readTimeout));
    }

    @FunctionalInterface
    private interface RestCall<T> {
        T call() throws IOException;
    }

    private <T> T logForbidden(RestCall<T> restCall) throws IOException {
        try {
            return restCall.call();
        } catch (ThrottlingException e) {
            if (Strings.CI.contains(e.getCanvasErrorMessage(), RATE_LIMIT_MESSAGE)) {
                log.error("Canvas has rate limited this request. Requested URL: [{}]", e.getRequestUrl());
            } else {
                log.error("Canvas refused this request (403 Forbidden): [{}]. Requested URL: [{}]", e.getCanvasErrorMessage(), e.getRequestUrl());
            }

            throw e;
        }
    }

}
