package edu.iu.terracotta.connectors.oneedtech.service.api.impl;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import edu.iu.terracotta.connectors.generic.annotation.TerracottaConnector;
import edu.iu.terracotta.connectors.generic.dao.entity.api.ApiOneUseToken;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.model.enums.LmsConnector;
import edu.iu.terracotta.connectors.generic.dao.repository.api.ApiOneUseTokenRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.PlatformDeploymentRepository;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import edu.iu.terracotta.connectors.generic.service.api.impl.LmsOAuthState;
import edu.iu.terracotta.connectors.generic.service.lti.LtiDataService;

import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.distribute.ExperimentImport;
import edu.iu.terracotta.dao.entity.messaging.conditional.MessageConditionalText;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainer;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainerConfiguration;
import edu.iu.terracotta.dao.entity.messaging.content.MessageContent;
import edu.iu.terracotta.dao.entity.messaging.message.Message;
import edu.iu.terracotta.dao.entity.messaging.message.MessageConfiguration;
import edu.iu.terracotta.dao.entity.messaging.recipient.MessageRecipientRule;
import edu.iu.terracotta.dao.entity.messaging.recipient.MessageRecipientRuleSet;
import edu.iu.terracotta.dao.exceptions.AnswerNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AnswerSubmissionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AssessmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AssignmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ConditionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExperimentImportNotFoundException;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExposureNotMatchingException;
import edu.iu.terracotta.dao.exceptions.GroupNotMatchingException;
import edu.iu.terracotta.dao.exceptions.OutcomeNotMatchingException;
import edu.iu.terracotta.dao.exceptions.OutcomeScoreNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotMatchingException;
import edu.iu.terracotta.dao.exceptions.QuestionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.QuestionSubmissionCommentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.QuestionSubmissionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.SubmissionCommentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.SubmissionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.TreatmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.integrations.IntegrationOwnerNotMatchingException;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.exceptions.BadTokenException;
import edu.iu.terracotta.exceptions.ConditionsLockedException;
import edu.iu.terracotta.exceptions.ExperimentLockedException;
import edu.iu.terracotta.exceptions.messaging.MessageConditionalTextNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageConfigurationNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageContainerConfigurationNotFoundException;
import edu.iu.terracotta.exceptions.messaging.MessageContainerNotFoundException;
import edu.iu.terracotta.exceptions.messaging.MessageContainerNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageContainerOwnerNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageContentNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageNotFoundException;
import edu.iu.terracotta.exceptions.messaging.MessageNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageOwnerNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageRuleNotMatchingException;
import edu.iu.terracotta.exceptions.messaging.MessageRuleSetNotMatchingException;
import edu.iu.terracotta.utils.LtiStrings;
import edu.iu.terracotta.utils.TextConstants;
import edu.iu.terracotta.utils.lti.Lti3Request;
import edu.iu.terracotta.utils.oauth.OAuthUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Header;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.Jwts.SIG;
import io.jsonwebtoken.Locator;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static edu.iu.terracotta.connectors.generic.dao.model.enums.jwt.JwtClaim.CONTEXT_ID;
import static edu.iu.terracotta.connectors.generic.dao.model.enums.jwt.JwtClaim.NONCE;
import static edu.iu.terracotta.connectors.generic.dao.model.enums.jwt.JwtClaim.PLATFORM_DEPLOYMENT_ID;
import static edu.iu.terracotta.connectors.generic.dao.model.enums.jwt.JwtClaim.ROLES;
import static edu.iu.terracotta.connectors.oneedtech.dao.model.enums.jwt.OneEdTechJwtClaim.ONE_ED_TECH;
import static edu.iu.terracotta.connectors.oneedtech.dao.model.enums.jwt.OneEdTechJwtClaim.USER_ID;

@Slf4j
@Service
@RequiredArgsConstructor
@TerracottaConnector(LmsConnector.ONE_ED_TECH)
@SuppressWarnings({"unchecked", "PMD.GuardLogStatement"})
public class OneEdTechApiJwtServiceImpl implements ApiJwtService {

    private static final String ISSUER_LMS_OAUTH_API_TOKEN_REQUEST = "lmsOAuthAPITokenRequest";
    private static final String JWT_REQUEST_HEADER_NAME = "Authorization";
    private static final String JWT_BEARER_TYPE = "Bearer";
    private static final String QUERY_PARAM_NAME = "token";
    private static final String CLAIM_ASSIGNMENT_ID = "assignmentId";
    private static final String CLAIM_EXPERIMENT_ID = "experimentId";

    // JsonMapper is thread-safe once built; reuse one shared instance instead of building a
    // fresh mapper on every unsecureToken() call.
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final ApiOneUseTokenRepository apiOneUseTokenRepository;
    private final AssignmentRepository assignmentRepository;
    private final ExperimentRepository experimentRepository;
    private final PlatformDeploymentRepository platformDeploymentRepository;
    private final LtiDataService ltiDataService;

    @Value("${app.token.logging.enabled:true}")
    private boolean tokenLoggingEnabled;

    /**
     * This will check that the state has been signed by us and retrieve the issuer private key.
     * We could add here other checks if we want (like the expiration of the state, nonce used only once, etc...)
     */
    //Here we could add other checks like expiration of the state (not implemented)
    @Override
    public Jws<Claims> validateToken(String token) {
        // This is done because each state is signed with a different key based on the issuer... so
        // we don't know the key and we need to check it pre-extracting the claims and finding the kid
        try {
            return Jwts.parser().keyLocator(
                new Locator<Key>() {
                    @Override
                    public Key locate(Header header) {
                        if (header instanceof JwsHeader) {
                            PublicKey toolPublicKey;

                            try {
                                // We are dealing with RS256 encryption, so we have some Oauth utils to manage the keys and
                                // convert them to keys from the string stored in DB. There are for sure other ways to manage this.
                                toolPublicKey = OAuthUtils.loadPublicKey(ltiDataService.getOwnPublicKey());
                            } catch (GeneralSecurityException ex) {
                                log.error("Error validating the state. Error generating the tool public key", ex);
                                return null;
                            }
                            return toolPublicKey;
                                }

                                return null;
                            }
                }
            )
            .build()
            .parseSignedClaims(token);
        } catch (ExpiredJwtException e) {
            log.warn("JWT expired. {}", e.getMessage());
            return null;
        }
        // If we are on this point, then the state signature has been validated. We can start other tasks now.
    }

    @Override
    public boolean validateFileToken(String token, String fileId) {
        Jws<Claims> claims = validateToken(token);

        if (claims != null) {
            if (claims.getPayload().get("fileId").toString().equals(fileId)) {
                return true;
            }
        }

        return false;
    }

    @Override
    public Map<String, Object> unsecureToken(String token, PlatformDeployment platformDeployment) {
        String jwtPayload = new String(Base64.getDecoder().decode(token));

        try {
            return JSON_MAPPER
                .readValue(
                    jwtPayload,
                    new TypeReference<Map<String,Object>>() {}
                );
        } catch (JacksonException e) {
            throw new IllegalStateException("Request is not a valid LTI3 request.", e);
        }
    }

    @Override
    public String buildJwt(long platformDeploymentId, String userKey, Claims claims) throws GeneralSecurityException, IOException {
        // read as plain Objects rather than String.class: a token issued before the uuid
        // migration still carries these claims as numbers, and jjwt throws RequiredTypeException
        // on a type mismatch rather than converting. Resolving through the same dual-format
        // helpers the launch path uses lets a session that was open across the deploy refresh
        // normally instead of failing on its first refresh.
        UUID assignmentId = resolveAssignmentUuid(Objects.toString(claims.get(CLAIM_ASSIGNMENT_ID), null));
        UUID experimentId = resolveExperimentUuid(Objects.toString(claims.get(CLAIM_EXPERIMENT_ID), null));

        return buildJwt(
            true,
            claims.get("roles", List.class),
            claims.get("contextId", Long.class),
            platformDeploymentId,
            userKey,
            assignmentId,
            experimentId,
            claims.get("consent", Boolean.class),
            claims.get("oneEdTechUserId", String.class),
            claims.get("oneEdTechUserGlobalId", String.class),
            claims.get("oneEdTechLoginId", String.class),
            claims.get("oneEdTechUserName", String.class),
            claims.get("oneEdTechCourseId", String.class),
            claims.get("oneEdTechAssignmentId", String.class),
            claims.get("dueAt", String.class),
            claims.get("lockAt", String.class),
            claims.get("unlockAt", String.class),
            claims.get("nonce", String.class),
            claims.get("allowedAttempts", Integer.class),
            claims.get("studentAttempts", Integer.class)
        );
    }

    @Override
    public String buildJwt(boolean oneUse,
        List<String> roles,
        Long contextId,
        Long platformDeploymentId,
        String userId,
        UUID assignmentId,
        UUID experimentId,
        Boolean consent,
        String oneEdTechUserId,
        String oneEdTechUserGlobalId,
        String oneEdTechLoginId,
        String oneEdTechUserName,
        String oneEdTechCourseId,
        String oneEdTechAssignmentId,
        String dueAt,
        String lockAt,
        String unlockAt,
        String nonce,
        Integer allowedAttempts,
        Integer studentAttempts
    ) throws GeneralSecurityException, IOException {
        return buildJwt(oneUse, ISSUER_TERRACOTTA_API, roles, contextId, platformDeploymentId, userId, assignmentId,
                experimentId, consent, oneEdTechUserId, oneEdTechUserGlobalId, oneEdTechLoginId, oneEdTechUserName, oneEdTechCourseId,
                oneEdTechAssignmentId, dueAt, lockAt, unlockAt, nonce, allowedAttempts, studentAttempts);
    }

    private String buildJwt(boolean oneUse,
        String issuer,
        List<String> roles,
        Long contextId,
        Long platformDeploymentId,
        String userId,
        UUID assignmentId,
        UUID experimentId,
        Boolean consent,
        String oneEdTechUserId,
        String oneEdTechUserGlobalId,
        String oneEdTechLoginId,
        String oneEdTechUserName,
        String oneEdTechCourseId,
        String oneEdTechAssignmentId,
        String dueAt,
        String lockAt,
        String unlockAt,
        String nonce,
        Integer allowedAttempts,
        Integer studentAttempts
    ) throws GeneralSecurityException, IOException {

        int length = 3600;

        // We only allow 30 seconds (surely we can low that) for the one time token, because that one must be traded immediately
        if (oneUse) {
            length = 300;
        }

        Date date = new Date();
        PrivateKey toolPrivateKey = OAuthUtils.loadPrivateKey(ltiDataService.getOwnPrivateKey());
        Optional<PlatformDeployment> platformDeployment = platformDeploymentRepository.findById(platformDeploymentId);

        JwtBuilder builder = Jwts.builder()
            .header()
            .add(LtiStrings.KID, TextConstants.DEFAULT_KID)
            .add(LtiStrings.TYP, LtiStrings.JWT)
            .and()
            .issuer(issuer)
            .subject(userId) // The clientId
            .audience()
            .add(platformDeployment.isPresent() ? platformDeployment.get().getLocalUrl() : PlatformDeployment.LOCAL_URL) // We send here the authToken url.
            .and()
            .expiration(DateUtils.addSeconds(date, length)) // a java.util.Date
            .notBefore(date) // a java.util.Date
            .issuedAt(date) // for example, now
            .claim("contextId", contextId) // This is an specific claim to ask for tokens.
            .claim("platformDeploymentId", platformDeploymentId) // This is an specific claim to ask for tokens.
            .claim("userId", userId) // This is an specific claim to ask for tokens.
            .claim("roles", roles)
            .claim(CLAIM_ASSIGNMENT_ID, Objects.toString(assignmentId, null))
            .claim("consent", consent)
            .claim(CLAIM_EXPERIMENT_ID, Objects.toString(experimentId, null))
            .claim("oneUse", oneUse) // This is an specific claim to ask for tokens.
            .claim("oneEdTechUserId", oneEdTechUserId)
            .claim("oneEdTechUserGlobalId", oneEdTechUserGlobalId)
            .claim("oneEdTechLoginId", oneEdTechLoginId)
            .claim("oneEdTechUserName", oneEdTechUserName)
            .claim("oneEdTechCourseId", oneEdTechCourseId)
            .claim("oneEdTechAssignmentId", oneEdTechAssignmentId)
            .claim("dueAt", dueAt)
            .claim("lockAt", lockAt)
            .claim("unlockAt", unlockAt)
            .claim("nonce", nonce)
            .claim("allowedAttempts", allowedAttempts)
            .claim("studentAttempts", studentAttempts)
            .signWith(toolPrivateKey, SIG.RS256);  //We sign it with our own private key. The platform has the public one.

        String token = builder.compact();

        if (oneUse) {
            apiOneUseTokenRepository.save(new ApiOneUseToken(token));
        }

        if (tokenLoggingEnabled) {
            log.debug("Token Request: \n {} \n", token);
        }

        return token;
    }

    /**
     * This JWT will contain the token request
     */
    @Override
    public String buildJwt(boolean oneUse, Lti3Request lti3Request) throws GeneralSecurityException, IOException {
        return buildJwt(oneUse, ISSUER_TERRACOTTA_API, lti3Request);
    }

    private String buildJwt(boolean oneUse, String issuer, Lti3Request lti3Request) throws GeneralSecurityException, IOException {
        String targetLinkUrl = lti3Request.getLtiTargetLinkUrl();
        MultiValueMap<String, String> queryParams = UriComponentsBuilder.fromUriString(targetLinkUrl).build().getQueryParams();
        String assignmentIdText = queryParams.getFirst("assignment");
        UUID assignmentId = resolveAssignmentUuid(assignmentIdText);

        String consentText = queryParams.getFirst("consent");
        boolean consent = BooleanUtils.toBoolean(consentText);

        String experimentIdText = queryParams.getFirst("experiment");
        UUID experimentId = resolveExperimentUuid(experimentIdText);

        return buildJwt(oneUse, issuer, lti3Request.getLtiRoles(),
            lti3Request.getContext().getContextId(),
            lti3Request.getKey().getKeyId(),
            lti3Request.getUser().getUserKey(),
            assignmentId,
            experimentId,
            consent,
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_user_id", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_user_global_id", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_login_id", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_user_name", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_course_id", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "oneEdTech_assignment_id", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "due_at", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "lock_at", ""),
            MapUtils.getString(lti3Request.getLtiCustom(), "unlock_at", ""),
            lti3Request.getNonce(),
            extractAllowedAttempts(lti3Request.getLtiCustom()),
            extractStudentAttempts(lti3Request.getLtiCustom()));
    }

    @Override
    public String generateStateForAPITokenRequest(Lti3Request lti3Request) throws GeneralSecurityException, IOException {
        // only who is authorizing: the LMS stores the state in its session (see LmsOAuthState)
        return LmsOAuthState.build(ltiDataService.getOwnPrivateKey(), ISSUER_LMS_OAUTH_API_TOKEN_REQUEST, lti3Request.getKey().getKeyId(), lti3Request.getUser().getUserKey());
    }

    @Override
    public Optional<Jws<Claims>> validateStateForAPITokenRequest(String state) {
        Jws<Claims> claims = validateToken(state);

        if (claims != null) {
            String issuer = claims.getPayload().getIssuer();

            if (!ISSUER_LMS_OAUTH_API_TOKEN_REQUEST.equals(issuer)) {
                return Optional.empty();
            }

            return Optional.of(claims);
        } else {
            return Optional.empty();
        }
    }

    @Override
    public String buildFileToken(String fileId, String localUrl) throws GeneralSecurityException {
        Date date = new Date();
        PrivateKey toolPrivateKey = OAuthUtils.loadPrivateKey(ltiDataService.getOwnPrivateKey());
        JwtBuilder builder = Jwts.builder()
            .header()
            .add(LtiStrings.KID, TextConstants.DEFAULT_KID)
            .add(LtiStrings.TYP, LtiStrings.JWT)
            .and()
            .issuer("TERRACOTTA")
            .subject("no_user") // The clientId
            .audience()
            .add(localUrl)  //We send here the authToken url.
            .and()
            .expiration(DateUtils.addSeconds(date, 3600)) //a java.util.Date
            .notBefore(date) //a java.util.Date
            .issuedAt(date) // for example, now
            .claim("fileId", fileId)  //This is an specific claim to ask for tokens.
            .signWith(toolPrivateKey, SIG.RS256);  //We sign it with our own private key. The platform has the public one.
        String token = builder.compact();

        if (tokenLoggingEnabled) {
            log.debug("Token Request: \n {} \n", token);
        }

        return token;
    }

    @Override
    public String refreshToken(String token) throws GeneralSecurityException, IOException, BadTokenException {
        int length = 3600;
        Jws<Claims> tokenClaims = validateToken(token);

        if (tokenClaims == null) {
            throw new BadTokenException("Token is invalid.");
        }

        if (BooleanUtils.isTrue((Boolean) tokenClaims.getPayload().get("oneUse"))) {
            throw new BadTokenException("Trying to refresh an one use token");
        }

        Date date = new Date();
        PrivateKey toolPrivateKey = OAuthUtils.loadPrivateKey(ltiDataService.getOwnPrivateKey());
        JwtBuilder builder = Jwts.builder()
            .header()
            .add(LtiStrings.KID, tokenClaims.getHeader().getKeyId())
            .add(LtiStrings.TYP, LtiStrings.JWT)
            .and()
            .issuer(tokenClaims.getPayload().getIssuer())
            .subject(tokenClaims.getPayload().getSubject()) // The clientId
            .audience()
            .add(tokenClaims.getPayload().getAudience())  //We send here the authToken url.
            .and()
            .expiration(DateUtils.addSeconds(date, length)) //a java.util.Date
            .notBefore(date) //a java.util.Date
            .issuedAt(date) // for example, now
            .claim("contextId", tokenClaims.getPayload().get("contextId"))
            .claim("platformDeploymentId", tokenClaims.getPayload().get("platformDeploymentId"))
            .claim("userId", tokenClaims.getPayload().get("userId"))
            .claim("roles", tokenClaims.getPayload().get("roles"))
            .claim(CLAIM_ASSIGNMENT_ID, tokenClaims.getPayload().get(CLAIM_ASSIGNMENT_ID))
            .claim("consent", tokenClaims.getPayload().get("consent"))
            .claim(CLAIM_EXPERIMENT_ID, tokenClaims.getPayload().get(CLAIM_EXPERIMENT_ID))
            .claim("oneUse", false)
            .claim("oneEdTechUserId", tokenClaims.getPayload().get("oneEdTechUserId"))
            .claim("oneEdTechUserGlobalId", tokenClaims.getPayload().get("oneEdTechUserGlobalId"))
            .claim("oneEdTechLoginId", tokenClaims.getPayload().get("oneEdTechLoginId"))
            .claim("oneEdTechUserName", tokenClaims.getPayload().get("oneEdTechUserName"))
            .claim("oneEdTechCourseId", tokenClaims.getPayload().get("oneEdTechCourseId"))
            .claim("oneEdTechAssignmentId", tokenClaims.getPayload().get("oneEdTechAssignmentId"))
            .claim("dueAt", tokenClaims.getPayload().get("dueAt"))
            .claim("lockAt", tokenClaims.getPayload().get("lockAt"))
            .claim("unlockAt", tokenClaims.getPayload().get("unlockAt"))
            .claim("nonce", tokenClaims.getPayload().get("nonce"))
            .claim("allowedAttempts", tokenClaims.getPayload().get("allowedAttempts"))
            .claim("studentAttempts", tokenClaims.getPayload().get("studentAttempts"))
            .signWith(toolPrivateKey, SIG.RS256);  //We sign it with our own private key. The platform has the public one.

        String newToken = builder.compact();

        if (tokenLoggingEnabled) {
            log.debug("Token Request: \n {} \n", newToken);
        }

        return newToken;
    }

    @Override
    public String extractJwtStringValue(HttpServletRequest request, boolean allowQueryParam) {
        String rawHeaderValue = StringUtils.trimToNull(request.getHeader(JWT_REQUEST_HEADER_NAME));

        if (rawHeaderValue == null) {
            if (allowQueryParam) {
                return StringUtils.trimToNull(request.getParameter(QUERY_PARAM_NAME));
            }
        }

        if (rawHeaderValue == null) {
            return null;
        }

        // very similar to BearerTokenExtractor.java in Spring spring-security-oauth2
        if (isBearerToken(rawHeaderValue)) {
            return rawHeaderValue.substring(JWT_BEARER_TYPE.length()).trim();
        }

        return null;
    }

    @Override
    public SecuredInfo extractValues(HttpServletRequest request, boolean allowQueryParam) {
        String token = extractJwtStringValue(request, allowQueryParam);
        Jws<Claims> claims = validateToken(token);

        if (claims == null) {
            return null;
        }

        SecuredInfo securedInfo = new SecuredInfo();
        securedInfo.setUserId(claims.getPayload().get("userId").toString());
        securedInfo.setPlatformDeploymentId(Long.valueOf((Integer) claims.getPayload().get("platformDeploymentId")));
        securedInfo.setContextId(Long.valueOf((Integer) claims.getPayload().get("contextId")));
        securedInfo.setRoles((List<String>) claims.getPayload().get("roles"));
        securedInfo.setLmsUserId(claims.getPayload().get("oneEdTechUserId").toString());
        securedInfo.setLmsUserGlobalId(claims.getPayload().get("oneEdTechUserGlobalId").toString());
        securedInfo.setLmsLoginId(claims.getPayload().get("oneEdTechLoginId").toString());
        securedInfo.setLmsUserName(claims.getPayload().get("oneEdTechUserName").toString());
        securedInfo.setLmsCourseId(claims.getPayload().get("oneEdTechCourseId").toString());
        securedInfo.setLmsAssignmentId(claims.getPayload().get("oneEdTechAssignmentId").toString());
        securedInfo.setDueAt(extractTimestamp(claims,"dueAt"));
        securedInfo.setLockAt(extractTimestamp(claims,"lockAt"));
        securedInfo.setUnlockAt(extractTimestamp(claims,"unlockAt"));
        securedInfo.setNonce(claims.getPayload().get("nonce").toString());
        securedInfo.setConsent((Boolean)claims.getPayload().get("consent"));
        securedInfo.setAllowedAttempts(claims.getPayload().get("allowedAttempts", Integer.class));
        securedInfo.setStudentAttempts(claims.getPayload().get("studentAttempts", Integer.class));

        return securedInfo;
    }

    private Timestamp extractTimestamp(Jws<Claims> claims, String id) {
        Timestamp extracted;

        try {
            extracted = Timestamp.valueOf(LocalDateTime.parse(claims.getPayload().get(id).toString()));
        } catch (Exception ex) {
            return null;
        }

        return extracted;
    }

    @Override
    public ResponseEntity<String> getTimedToken(HttpServletRequest req) throws NumberFormatException, TerracottaConnectorException {
        return getTimedToken(
            extractJwtStringValue(
                req,
                true
            )
        );
    }

    @Override
    public ResponseEntity<String> getTimedToken(String token) throws NumberFormatException, TerracottaConnectorException {
        Jws<Claims> claims = validateToken(token);

        if (claims == null) {
            log.warn("JWS claims is null. Token: [{}]", token);
            return null;
        }

        if ((Boolean) claims.getPayload().get("oneUse")) {
            try {
                // experimentId and assignmentId are optionals so check the null. This token was
                // built by this same server's buildJwt() moments earlier, so these claims are
                // normally uuids already - resolving them the same way the launch path does
                // also covers a token minted just before a deploy of the uuid migration.
                UUID assignmentId = null;

                if (claims.getPayload().get(CLAIM_ASSIGNMENT_ID) != null) {
                    assignmentId = resolveAssignmentUuid(claims.getPayload().get(CLAIM_ASSIGNMENT_ID).toString());
                }

                UUID experimentId = null;

                if (claims.getPayload().get(CLAIM_EXPERIMENT_ID) != null) {
                    experimentId = resolveExperimentUuid(claims.getPayload().get(CLAIM_EXPERIMENT_ID).toString());
                }

                return new ResponseEntity<>(
                    buildJwt(
                        false,
                        (List<String>) claims.getPayload().get("roles"),
                        Long.parseLong(claims.getPayload().get("contextId").toString()),
                        Long.parseLong(claims.getPayload().get("platformDeploymentId").toString()),
                        claims.getPayload().get("userId").toString(),
                        assignmentId,
                        experimentId,
                        (Boolean) claims.getPayload().get("consent"),
                        claims.getPayload().get("oneEdTechUserId").toString(),
                        claims.getPayload().get("oneEdTechUserGlobalId").toString(),
                        claims.getPayload().get("oneEdTechLoginId").toString(),
                        claims.getPayload().get("oneEdTechUserName").toString(),
                        claims.getPayload().get("oneEdTechCourseId").toString(),
                        claims.getPayload().get("oneEdTechAssignmentId").toString(),
                        claims.getPayload().get("dueAt").toString(),
                        claims.getPayload().get("lockAt").toString(),
                        claims.getPayload().get("unlockAt").toString(),
                        claims.getPayload().get("nonce").toString(),
                        claims.getPayload().get("allowedAttempts", Integer.class),
                        claims.getPayload().get("studentAttempts", Integer.class))
                        , HttpStatus.OK);
            } catch (GeneralSecurityException | IOException e) {
                return new ResponseEntity<>("Error generating token: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
            }
        }

        return new ResponseEntity<>("Token passed was not a one time valid token", HttpStatus.UNAUTHORIZED);
    }

    /**
     * Resolves the "experiment" launch URL query parameter to a uuid, accepting both formats
     * permanently: a uuid (the current and only format for newly-written launch URLs) or a
     * legacy numeric experiment ID (already persisted, forever, in existing LMS courses' launch
     * URLs from before this migration). Existing LMS-stored launch URLs must keep working
     * indefinitely, so this dual-format resolution can never be removed.
     */
    private UUID resolveExperimentUuid(String experimentIdText) {
        if (StringUtils.isBlank(experimentIdText)) {
            return null;
        }

        try {
            return UUID.fromString(experimentIdText);
        } catch (IllegalArgumentException _) {
            // legacy numeric id, already persisted in an existing LMS course's launch URL -
            // resolve to the entity's uuid so the JWT claim (and everything downstream that
            // reads it) always sees a uuid regardless of which URL format the LMS happens to
            // have stored
            Experiment experiment = experimentRepository.findByExperimentId(parseLegacyId("experiment", experimentIdText));

            if (experiment == null) {
                // fail here, where the cause is obvious, rather than issuing a token with no
                // experiment claim - that only surfaces later as the frontend spinning forever on
                // a load that can never complete
                throw new IllegalArgumentException(String.format("Launch URL experiment ID [%s] does not match any experiment", experimentIdText));
            }

            return experiment.getUuid();
        }
    }

    /**
     * Resolves the "assignment" launch URL query parameter to a uuid. See
     * {@link #resolveExperimentUuid(String)} for why dual-format resolution is permanent.
     */
    private UUID resolveAssignmentUuid(String assignmentIdText) {
        if (StringUtils.isBlank(assignmentIdText)) {
            return null;
        }

        try {
            return UUID.fromString(assignmentIdText);
        } catch (IllegalArgumentException _) {
            Assignment assignment = assignmentRepository.findByAssignmentId(parseLegacyId("assignment", assignmentIdText));

            if (assignment == null) {
                throw new IllegalArgumentException(String.format("Launch URL assignment ID [%s] does not match any assignment", assignmentIdText));
            }

            return assignment.getUuid();
        }
    }

    // a launch URL id that is neither a uuid nor a legacy numeric id (e.g. "?assignment=undefined")
    // is a malformed link, not something to guess at - name the problem instead of letting
    // Long.parseLong's bare NumberFormatException escape the launch
    private long parseLegacyId(String parameter, String idText) {
        if (!StringUtils.isNumeric(idText)) {
            throw new IllegalArgumentException(String.format("Launch URL %s ID [%s] is neither a uuid nor a legacy numeric ID", parameter, idText));
        }

        try {
            return Long.parseLong(idText);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(String.format("Launch URL %s ID [%s] is neither a uuid nor a legacy numeric ID", parameter, idText), e);
        }
    }

    private Integer parseInt(Object value) {
        try {
            return value != null ? Integer.valueOf(value.toString()) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Get allowed_attempts from LTI custom claims (variable substitution). If
     * allowed_attempts claim exists, but the value is null, return -1 instead. The
     * special value -1 stands in place of null to indicate unlimited attempts since
     * the value of null is indistinguishable from there not being an
     * allowed_attempts claim.
     *
     * @param ltiCustomClaims
     * @return
     */
    private Integer extractAllowedAttempts(Map<String, Object> ltiCustomClaims) {
        if (ltiCustomClaims.containsKey("allowed_attempts")) {
            Integer allowedAttempts = parseInt(ltiCustomClaims.get("allowed_attempts"));

            if (allowedAttempts != null) {
                return allowedAttempts;
            } else if (ltiCustomClaims.get("allowed_attempts") == null) {
                return -1;
            }
        }

        return null;
    }

    /**
     * Get student_attempts from LTI custom claims (variable substitution). If
     * student_attempts claim exists, but the value is null, return 0 instead.
     *
     * @param ltiCustomClaims
     * @return
     */
    private Integer extractStudentAttempts(Map<String, Object> ltiCustomClaims) {
        if (ltiCustomClaims.containsKey("student_attempts")) {
            Integer allowedAttempts = parseInt(ltiCustomClaims.get("student_attempts"));

            if (allowedAttempts != null) {
                return allowedAttempts;
            } else if (ltiCustomClaims.get("student_attempts") == null) {
                return 0;
            }
        }

        return null;
    }

    private boolean isBearerToken(String rawHeaderValue) {
        return rawHeaderValue.toLowerCase(Locale.US).startsWith(JWT_BEARER_TYPE.toLowerCase(Locale.US));
    }

    @Override
    public boolean isAdmin(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isAdmin'");
    }

    @Override
    public boolean isTerracottaAdmin(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isTerracottaAdmin'");
    }

    @Override
    public boolean isInstructor(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isInstructor'");
    }

    @Override
    public boolean isInstructorOrHigher(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isInstructorOrHigher'");
    }

    @Override
    public boolean isLearner(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isLearner'");
    }

    @Override
    public boolean isLearnerOrHigher(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isLearnerOrHigher'");
    }

    @Override
    public boolean isGeneral(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isGeneral'");
    }

    @Override
    public boolean isTestStudent(SecuredInfo securedInfo) {
        throw new UnsupportedOperationException("Unimplemented method 'isTestStudent'");
    }

    @Override
    public Experiment experimentAllowed(SecuredInfo securedInfo, Long experimentId) throws BadTokenException, ExperimentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'experimentAllowed'");
    }

    @Override
    public boolean experimentLocked(Long experimentId, boolean throwException) throws ExperimentLockedException, ExperimentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'experimentLocked'");
    }

    @Override
    public boolean conditionsLocked(Long experimentId, boolean throwException) throws ConditionsLockedException, ExperimentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'conditionsLocked'");
    }

    @Override
    public void conditionAllowed(SecuredInfo securedInfo, Long experimentId, Long conditionId) throws ConditionNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'conditionAllowed'");
    }

    @Override
    public void participantAllowed(SecuredInfo securedInfo, Long experimentId, Long participantId) throws ParticipantNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'participantAllowed'");
    }

    @Override
    public Exposure exposureAllowed(SecuredInfo securedInfo, Long experimentId, Long exposureId) throws ExposureNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'exposureAllowed'");
    }

    @Override
    public void groupAllowed(SecuredInfo securedInfo, Long experimentId, Long groupId) throws GroupNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'groupAllowed'");
    }

    @Override
    public Assignment assignmentAllowed(SecuredInfo securedInfo, long experimentId, long assignmentId) throws AssignmentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'assignmentAllowed'");
    }

    @Override
    public Assignment assignmentAllowed(SecuredInfo securedInfo, long experimentId, long exposureId, long assignmentId) throws AssignmentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'assignmentAllowed'");
    }

    @Override
    public void treatmentAllowed(SecuredInfo securedInfo, Long experimentId, Long conditionId, Long treatmentId) throws TreatmentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'treatmentAllowed'");
    }

    @Override
    public void assessmentAllowed(SecuredInfo securedInfo, Long experimentId, Long conditionId, Long treatmentId, Long assessmentId) throws AssessmentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'assessmentAllowed'");
    }

    @Override
    public void questionAllowed(SecuredInfo securedInfo, Long assessmentId, Long questionId) throws QuestionNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'questionAllowed'");
    }

    @Override
    public void answerAllowed(SecuredInfo securedInfo, Long assessmentId, Long questionId, String answerType, Long answerId) throws AnswerNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'answerAllowed'");
    }

    @Override
    public void submissionAllowed(SecuredInfo securedInfo, Long assessmentId, Long submissionId) throws SubmissionNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'submissionAllowed'");
    }

    @Override
    public void questionSubmissionAllowed(SecuredInfo securedInfo, Long assessmentId, Long submissionId, Long questionSubmissionId) throws QuestionSubmissionNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'questionSubmissionAllowed'");
    }

    @Override
    public void submissionCommentAllowed(SecuredInfo securedInfo, Long assessmentId, Long submissionId, Long submissionCommentId) throws SubmissionCommentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'submissionCommentAllowed'");
    }

    @Override
    public void questionSubmissionCommentAllowed(SecuredInfo securedInfo, Long questionSubmissionId, Long questionSubmissionCommentId) throws QuestionSubmissionCommentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'questionSubmissionCommentAllowed'");
    }

    @Override
    public void outcomeAllowed(SecuredInfo securedInfo, Long experimentId, Long exposureId, Long outcomeId) throws OutcomeNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'outcomeAllowed'");
    }

    @Override
    public void outcomeScoreAllowed(SecuredInfo securedInfo, Long outcomeId, Long outcomeScoreId) throws OutcomeScoreNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'outcomeScoreAllowed'");
    }

    @Override
    public void answerSubmissionAllowed(SecuredInfo securedInfo, Long questionSubmissionId, String answerType, Long answerSubmissionId) throws AnswerSubmissionNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'answerSubmissionAllowed'");
    }

    @Override
    public void integrationAllowed(long questionId, UUID integrationUuid) throws IntegrationOwnerNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'integrationAllowed'");
    }

    @Override
    public SecuredInfo extractValues(String token) throws NumberFormatException, TerracottaConnectorException {
        Jws<Claims> claims = validateToken(token);

        if (claims == null) {
            return null;
        }

        return extractValues(claims);
    }

    @Override
    public SecuredInfo extractValues(Jws<Claims> claims) {
        SecuredInfo securedInfo = new SecuredInfo();
        securedInfo.setUserId(claims.getPayload().get(USER_ID.key()).toString());
        securedInfo.setPlatformDeploymentId(Long.valueOf((Integer) claims.getPayload().get(PLATFORM_DEPLOYMENT_ID.key())));
        securedInfo.setContextId(Long.valueOf((Integer) claims.getPayload().get(CONTEXT_ID.key())));
        securedInfo.setRoles((List<String>) claims.getPayload().get(ROLES.key()));
        securedInfo.setLmsUserId(claims.getPayload().get(USER_ID.key()).toString());
        securedInfo.setLmsUserGlobalId(claims.getPayload().get(USER_ID.key()).toString());
        securedInfo.setLmsLoginId(claims.getPayload().get(USER_ID.key()).toString());
        securedInfo.setLmsName(ONE_ED_TECH.key());
        securedInfo.setLmsUserName(claims.getPayload().get(USER_ID.key()).toString());
        securedInfo.setNonce(claims.getPayload().get(NONCE.key()).toString());

        return securedInfo;
    }

    @Override
    public ExperimentImport experimentImportAllowed(SecuredInfo securedInfo, UUID uuid) throws ExperimentImportNotFoundException {
        throw new UnsupportedOperationException("Unimplemented method 'experimentImportAllowed'");
    }

    @Override
    public MessageContainer messagingContainerAllowed(SecuredInfo securedInfo, long exposureId, UUID containerUuid)
            throws MessageContainerOwnerNotMatchingException, MessageContainerNotMatchingException, MessageContainerNotFoundException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingContainerAllowed'");
    }

    @Override
    public MessageContainerConfiguration messagingContainerConfigurationAllowed(SecuredInfo securedInfo, UUID containerUuid, UUID configurationId)
            throws MessageContainerOwnerNotMatchingException, MessageContainerNotMatchingException, MessageContainerNotFoundException, MessageContainerConfigurationNotFoundException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingContainerConfigurationAllowed'");
    }

    @Override
    public Message messagingAllowed(SecuredInfo securedInfo, UUID containerUuid, UUID messageUuid) throws MessageOwnerNotMatchingException, MessageNotMatchingException, MessageNotFoundException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingAllowed'");
    }

    @Override
    public MessageContent messagingContentAllowed(SecuredInfo securedInfo, UUID messageUuid, UUID contentUuid) throws MessageContentNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingContentAllowed'");
    }

    @Override
    public MessageConfiguration messagingConfigurationAllowed(SecuredInfo securedInfo, UUID messageUuid, UUID configurationUuid) throws MessageConfigurationNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingConfigurationAllowed'");
    }

    @Override
    public MessageRecipientRuleSet messagingRuleSetAllowed(SecuredInfo securedInfo, UUID messageUuid, UUID messageRuleSetUuid) throws MessageRuleSetNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingRuleSetAllowed'");
    }

    @Override
    public MessageRecipientRule messagingRuleAllowed(SecuredInfo securedInfo, UUID messageUuid, UUID messageRuleSetUuid) throws MessageRuleNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingRuleAllowed'");
    }

    @Override
    public MessageConditionalText messagingConditionalTextAllowed(SecuredInfo securedInfo, UUID contentUuid, UUID conditionalTextUuid) throws MessageContentNotMatchingException, MessageNotMatchingException, MessageConditionalTextNotMatchingException {
        throw new UnsupportedOperationException("Unimplemented method 'messagingConditionalTextAllowed'");
    }

}
