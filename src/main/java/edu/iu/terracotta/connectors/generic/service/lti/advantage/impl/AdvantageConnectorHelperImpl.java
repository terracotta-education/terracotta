package edu.iu.terracotta.connectors.generic.service.lti.advantage.impl;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.lti.LtiToken;
import edu.iu.terracotta.connectors.generic.dao.model.lti.ags.LineItem;
import edu.iu.terracotta.connectors.generic.dao.model.lti.ags.LineItems;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.helper.ExceptionMessageGenerator;
import edu.iu.terracotta.connectors.generic.service.lti.LtiJwtService;
import edu.iu.terracotta.connectors.generic.service.lti.advantage.AdvantageConnectorHelper;
import edu.iu.terracotta.utils.LtiStrings;
import edu.iu.terracotta.utils.TextConstants;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement", "rawtypes"})
public class AdvantageConnectorHelperImpl implements AdvantageConnectorHelper {

    private final LtiJwtService ltijwtService;
    private final ExceptionMessageGenerator exceptionMessageGenerator;
    private final Map<String, CachedToken> tokenCache = new ConcurrentHashMap<>();

    // RestTemplate is thread-safe once constructed and has no per-request mutable state, so a
    // single shared instance is reused for every AGS/NRPS/registration/OAuth call instead of
    // allocating a new client (and request factory) on every outbound request. Its request
    // factory is replaced with a timeout-configured one in init() below, once the @Value fields
    // are populated - a field initializer runs before Spring injects those.
    private final RestTemplate restTemplate = new RestTemplate(new BufferingClientHttpRequestFactory(new SimpleClientHttpRequestFactory()));

    @Value("${app.token.logging.enabled:true}")
    private boolean tokenLoggingEnabled;

    // without these, a hung/slow LMS response (e.g. partway through paginating a huge course
    // roster) can block a thread indefinitely instead of failing cleanly
    @Value("${app.lti.advantage.connect.timeout.ms:10000}")
    private int connectTimeoutMs;

    // 60 seconds: Canvas can take more than 30 to list the line items of a large course
    @Value("${app.lti.advantage.read.timeout.ms:60000}")
    private int readTimeoutMs;

    @PostConstruct
    public void init() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeoutMs);
        requestFactory.setReadTimeout(readTimeoutMs);
        restTemplate.setRequestFactory(new BufferingClientHttpRequestFactory(requestFactory));
    }

    @Override
    public HttpEntity createRequestEntity(String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + apiKey);

        return new HttpEntity<>(headers);
    }

    @Override
    public HttpEntity createTokenizedRequestEntity(LtiToken ltiToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());

        return new HttpEntity<>(headers);
    }

    @Override
    public HttpEntity createTokenizedRequestEntityWithAccept(LtiToken ltiToken, String accept) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());
        headers.set(HttpHeaders.ACCEPT, accept);

        return new HttpEntity<>(headers);
    }

    @Override
    public HttpEntity createTokenizedRequestEntityWithAcceptAndContentType(LtiToken ltiToken, String accept, String contentType) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());
        headers.set(HttpHeaders.ACCEPT, accept);
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);

        return new HttpEntity<>(headers);
    }

    @Override
    public HttpEntity<LineItem> createTokenizedRequestEntity(LtiToken ltiToken, LineItem lineItem) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());

        return new HttpEntity<>(lineItem, headers);
    }

    @Override
    public HttpEntity<LineItem> createTokenizedRequestEntityWithAcceptAndContentType(LtiToken ltiToken, LineItem lineItem, String accept, String contentType) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());
        headers.set(HttpHeaders.ACCEPT, accept);
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);

        return new HttpEntity<>(lineItem, headers);
    }

    @Override
    public HttpEntity<LineItems> createTokenizedRequestEntity(LtiToken ltiToken, LineItems lineItems) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());

        return new HttpEntity<>(lineItems, headers);
    }

    @Override
    public HttpEntity<String> createTokenizedRequestEntity(LtiToken ltiToken, String score) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TextConstants.BEARER + ltiToken.getAccess_token());
        headers.set(HttpHeaders.CONTENT_TYPE, "application/vnd.ims.lis.v1.score+json");

        return new HttpEntity<>(score, headers);
    }

    // Asking for a token. The scope will come in the scope parameter
    // The platformDeployment has the URL to ask for the token.
    @Override
    public LtiToken getToken(PlatformDeployment platformDeployment, String scope) throws ConnectionException {
        String cacheKey = platformDeployment.getKeyId() + "|" + scope;
        CachedToken cached = tokenCache.get(cacheKey);

        if (cached != null && cached.isFresh()) {
            return cached.token();
        }

        try {
            HttpEntity request = createTokenRequest(scope, platformDeployment);
            String postTokenUrl = platformDeployment.getOAuth2TokenUrl();

            if (tokenLoggingEnabled) {
                log.debug("POST_TOKEN_URL -  " + postTokenUrl);
            }

            ResponseEntity<LtiToken> reportPostResponse = postEntity(postTokenUrl, request, platformDeployment, scope);

            if (reportPostResponse == null) {
                log.warn("Problem getting the token for platformDeployment [{}]", platformDeployment.getKeyId());
                throw new ConnectionException("Problem getting the token");
            }

            if (!reportPostResponse.getStatusCode().is2xxSuccessful()) {
                String exceptionMsg = "Can't get the token: " + reportPostResponse.getStatusCode();
                log.error(exceptionMsg);
                throw new ConnectionException(exceptionMsg);
            }

            LtiToken token = reportPostResponse.getBody();
            // buffer of 60 seconds to avoid using a token that expires mid-request
            tokenCache.put(cacheKey, new CachedToken(token, Instant.now().plusSeconds(token.getExpires_in() - 60)));

            return token;
        } catch (Exception e) {
            log.error("Error getting the token: '{}'", e.getMessage());
            StringBuilder exceptionMsg = new StringBuilder();
            exceptionMsg.append("Can't get the token. Exception");
            log.error(exceptionMsg.toString());
            throw new ConnectionException(exceptionMessageGenerator.exceptionMessage(exceptionMsg.toString(), e));
        }
    }

    private record CachedToken(LtiToken token, Instant expiresAt) {
        boolean isFresh() {
            return Instant.now().isBefore(expiresAt);
        }
    }

    private ResponseEntity<LtiToken> postEntity(String postTokenUrl, HttpEntity request, PlatformDeployment platformDeployment, String scope) throws GeneralSecurityException, IOException {
        RestTemplate restTemplate = createRestTemplate();

        try {
            return restTemplate.postForEntity(postTokenUrl, request, LtiToken.class);
        } catch (Exception ex) {
            log.error("Error getting the token for platformDeployment [{}]: '{}'. Retrying with a JSON payload", platformDeployment.getKeyId(), ex.getMessage());

            try {
                HttpEntity request2 = createTokenRequestJSON(scope, platformDeployment);
                return restTemplate.postForEntity(postTokenUrl, request2, LtiToken.class);
            } catch (Exception jsonRetryEx) {
                // the JSON payload retry is a fallback for a non-compliant IdP; when it also
                // fails, surface the original form-encoded failure (the actual cause) rather than
                // the retry's failure, since a spec-compliant OAuth2 token endpoint only parses
                // application/x-www-form-urlencoded bodies and will always reject a JSON one with
                // a generic "missing parameter" error that masks what really went wrong
                if (ex != jsonRetryEx) {
                    ex.addSuppressed(jsonRetryEx);
                }

                throw ex;
            }
        }
    }

    // This is specific to request a token.
    private HttpEntity createTokenRequest(String scope, PlatformDeployment platformDeployment) throws GeneralSecurityException, IOException {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
        map.add(LtiStrings.OAUTH_GRANT_TYPE, LtiStrings.OAUTH_GRANT_TYPE_CLIENT_CREDENTIALS);
        // This is standard too
        map.add(LtiStrings.OAUTH_CLIENT_ASSERTION_TYPE, LtiStrings.OAUTH_CLIENT_ASSERTION_TYPE_JWT_BEARER);
        //This is special (see the generateTokenRequestJWT method for more comments)
        map.add(LtiStrings.OAUTH_CLIENT_ASSERTION, ltijwtService.generateTokenRequestJWT(platformDeployment));
        //We need to pass the scope of the token, meaning, the service we want to allow with this token.
        map.add(LtiStrings.OAUTH_SCOPE, scope);

        return new HttpEntity<>(map, headers);
    }

    // This is specific to request a token.
    private HttpEntity createTokenRequestJSON(String scope, PlatformDeployment platformDeployment) throws GeneralSecurityException, IOException {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        JSONObject parameterJson = new JSONObject();
        // The grant type is client credentials always
        parameterJson.put(LtiStrings.OAUTH_GRANT_TYPE, LtiStrings.OAUTH_GRANT_TYPE_CLIENT_CREDENTIALS);
        // This is standard too
        parameterJson.put(LtiStrings.OAUTH_CLIENT_ASSERTION_TYPE, LtiStrings.OAUTH_CLIENT_ASSERTION_TYPE_JWT_BEARER);
        //This is special (see the generateTokenRequestJWT method for more comments)
        parameterJson.put(LtiStrings.OAUTH_CLIENT_ASSERTION, ltijwtService.generateTokenRequestJWT(platformDeployment));
        //We need to pass the scope of the token, meaning, the service we want to allow with this token.
        parameterJson.put(LtiStrings.OAUTH_SCOPE, scope);

        return new HttpEntity<>(parameterJson.toString(), headers);
    }

    @Override
    public RestTemplate createRestTemplate() {
        return restTemplate;
    }

    @Override
    public String nextPage(HttpHeaders headers) {
        List<String> links = headers.get("link");

        if (CollectionUtils.isNotEmpty(links)) {
            String link = links.get(0);
            String[] tokens = StringUtils.split(link, ",");
            String url = indexOf(tokens);

            if (StringUtils.isNotEmpty(url)) {
                return URLDecoder.decode(url, StandardCharsets.UTF_8);
            }
        }

        return null;
    }

    private String indexOf(String[] tokens) {
        for (String token : tokens) {
            if (Strings.CS.contains(token, "rel=\"next\"")) {
                return StringUtils.substring(token, token.indexOf("<") + 1, token.indexOf(">"));
            }
        }

        return null;
    }

}
