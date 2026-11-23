package edu.iu.terracotta.utils;

import lombok.experimental.UtilityClass;

@UtilityClass
public final class LtiStrings {

    public static final int ROLE_STUDENT = 0;
    public static final int ROLE_INSTRUCTOR = 1;
    public static final int ROLE_ADMIN = 2;

    //Those are used by the session.
    public static final String LTI_SESSION_USER_ID = "user_id";
    public static final String LTI_SESSION_USER_ROLE = "user_role";
    public static final String LTI_SESSION_CONTEXT_ID = "context_id";
    public static final String LTI_SESSION_TOOL_DEPLOYMENT_ID = "tool_deployment_id";

    //BASICS
    public static final String LTI_MESSAGE_TYPE = "https://purl.imsglobal.org/spec/lti/claim/message_type";
    public static final String LTI_VERSION = "https://purl.imsglobal.org/spec/lti/claim/version";
    public static final String LTI_DEPLOYMENT_ID = "https://purl.imsglobal.org/spec/lti/claim/deployment_id";
    public static final String LTI_DATA = "https://purl.imsglobal.org/spec/lti-dl/claim/data";
    public static final String LTI_CONTENT_ITEMS = "https://purl.imsglobal.org/spec/lti-dl/claim/content_items";

    //RESOURCE_LINK
    public static final String LTI_LINK = "https://purl.imsglobal.org/spec/lti/claim/resource_link";
    public static final String LTI_LINK_ID = "id";
    public static final String LTI_LINK_DESC = "description";
    public static final String LTI_LINK_TITLE = "title";

    //ROLES
    public static final String LTI_ROLES = "https://purl.imsglobal.org/spec/lti/claim/roles";
    public static final String LTI_ROLE_SCOPE_MENTOR = "https://purl.imsglobal.org/spec/lti/claim/role_scope_mentor";
    //ROLES INSTITUTION
    public static final String LTI_ROLE_STUDENT = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Student";
    public static final String LTI_ROLE_TEST_STUDENT = "http://purl.imsglobal.org/vocab/lti/system/person#TestUser";
    public static final String LTI_ROLE_LEARNER = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Learner";
    public static final String LTI_ROLE_MENTOR = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Mentor";
    public static final String LTI_ROLE_INSTRUCTOR = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Instructor";
    public static final String LTI_ROLE_GUEST = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Guest";
    public static final String LTI_ROLE_OTHER = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Other";
    public static final String LTI_ROLE_STAFF = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Staff";
    public static final String LTI_ROLE_ALUMNI = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Alumni";
    public static final String LTI_ROLE_FACULTY = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Faculty";
    public static final String LTI_ROLE_MEMBER = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Member";
    public static final String LTI_ROLE_OBSERVER = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Observer";
    public static final String LTI_ROLE_PROSPECTIVE_STUDENT = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#ProspectiveStudent";
    public static final String LTI_ROLE_ADMIN = "http://purl.imsglobal.org/vocab/lis/v2/institution/person#Administrator";
    //ROLES MEMBERSHIP
    //TODO Each of these has several sub-roles. Maybe it is better just to keep in the constant the "prefix" and find the role with the suffix(es)
    public static final String LTI_ROLE_MEMBERSHIP_ADMIN = "http://purl.imsglobal.org/vocab/lis/v2/membership#Administrator";
    public static final String LTI_ROLE_MEMBERSHIP_CONTENT_DEVELOPER = "http://purl.imsglobal.org/vocab/lis/v2/membership#ContentDeveloper";
    public static final String LTI_ROLE_MEMBERSHIP_INSTRUCTOR = "http://purl.imsglobal.org/vocab/lis/v2/membership#Instructor";
    public static final String LTI_ROLE_MEMBERSHIP_LEARNER = "http://purl.imsglobal.org/vocab/lis/v2/membership#Learner";
    public static final String LTI_ROLE_MEMBERSHIP_MENTOR = "http://purl.imsglobal.org/vocab/lis/v2/membership#Mentor";
    public static final String LTI_ROLE_MEMBERSHIP_MANAGER = "http://purl.imsglobal.org/vocab/lis/v2/membership#Manager";
    public static final String LTI_ROLE_MEMBERSHIP_MEMBER = "http://purl.imsglobal.org/vocab/lis/v2/membership#Member";
    public static final String LTI_ROLE_MEMBERSHIP_OFFICER = "http://purl.imsglobal.org/vocab/lis/v2/membership#Officer";
    //ROLES SYSTEM
    public static final String LTI_ROLE_SYS_ADMINISTRATOR = "http://purl.imsglobal.org/vocab/lis/v2/system/person#Administrator";
    public static final String LTI_ROLE_NONE = "http://purl.imsglobal.org/vocab/lis/v2/system/person#None";
    public static final String LTI_ROLE_GENERAL = "http://purl.imsglobal.org/vocab/lis/v2/system/person#User";
    public static final String LTI_ROLE_ACCOUNT_ADMIN = "http://purl.imsglobal.org/vocab/lis/v2/system/person#AccountAdmin";
    public static final String LTI_ROLE_CREATOR = "http://purl.imsglobal.org/vocab/lis/v2/system/person#Creator";
    public static final String LTI_ROLE_SYS_ADMIN = "http://purl.imsglobal.org/vocab/lis/v2/system/person#SysAdmin";
    public static final String LTI_ROLE_SYS_SUPPORT = "http://purl.imsglobal.org/vocab/lis/v2/system/person#SysSupport";

    //CONTEXT
    public static final String LTI_CONTEXT = "https://purl.imsglobal.org/spec/lti/claim/context";
    public static final String LTI_CONTEXT_ID = "id";
    public static final String LTI_CONTEXT_TYPE = "type";
    public static final String LTI_CONTEXT_LABEL = "label";
    public static final String LTI_CONTEXT_TITLE = "title";
    public static final String LTI_CONTEXT_TYPE_COURSE_TEMPLATE = "http://purl.imsglobal.org/vocab/lis/v2/course#CourseTemplate";
    public static final String LTI_CONTEXT_TYPE_COURSE_OFFERING = "http://purl.imsglobal.org/vocab/lis/v2/course#CourseOffering";
    public static final String LTI_CONTEXT_TYPE_COURSE_SECTION = "http://purl.imsglobal.org/vocab/lis/v2/course#CourseSection";
    public static final String LTI_CONTEXT_TYPE_GROUP = "http://purl.imsglobal.org/vocab/lis/v2/course#Group";

    //PLATFORM
    public static final String LTI_PLATFORM = "https://purl.imsglobal.org/spec/lti/claim/tool_platform";
    public static final String LTI_PLATFORM_GUID = "guid";
    public static final String LTI_PLATFORM_CONTACT_EMAIL = "contact_email";
    public static final String LTI_PLATFORM_DESC = "description";
    public static final String LTI_PLATFORM_NAME = "name";
    public static final String LTI_PLATFORM_URL = "url";
    public static final String LTI_PLATFORM_PRODUCT = "product_family_code";
    public static final String LTI_PLATFORM_PRODUCT_FAMILY_CODE = "product_family_code";
    public static final String LTI_PLATFORM_VERSION = "version";

    //LAUNCH_PRESENTATION
    public static final String LTI_LAUNCH_PRESENTATION = "https://purl.imsglobal.org/spec/lti/claim/launch_presentation";
    public static final String LTI_PRES_TARGET = "document_target";
    public static final String LTI_PRES_WIDTH = "width";
    public static final String LTI_PRES_HEIGHT = "height";
    public static final String LTI_PRES_RETURN_URL = "return_url";
    public static final String LTI_PRES_LOCALE = "locale";
    public static final String LTI_PRES_RETURN_URL_PARAMETER_ERROR_MSG = "_ltierrormsg";
    public static final String LTI_PRES_RETURN_URL_PARAMETER_MSG = "_ltimsg";
    public static final String LTI_PRES_RETURN_URL_PARAMETER_ERROR_LOG = "_ltierrorlog";
    public static final String LTI_PRES_RETURN_URL_PARAMETER_LOG = "_ltilog";

    //LIS
    public static final String LTI_LIS = "https://purl.imsglobal.org/spec/lti/claim/lis";
    public static final String LTI_PERSON_SOURCEDID = "person_sourcedid";
    public static final String LTI_COURSE_OFFERING_SOURCEDID = "course_offering_sourcedid";
    public static final String LTI_COURSE_SECTION_SOURCEDID = "course_section_sourcedid";

    //CUSTOM AND EXTENSION TEST
    public static final String LTI_EXTENSION = "https://www.example.com/extension";
    public static final String LTI_CUSTOM = "https://purl.imsglobal.org/spec/lti/claim/custom";

    //OTHERS
    public static final String LTI_NAME = "name";
    public static final String LTI_GIVEN_NAME = "given_name";
    public static final String LTI_FAMILY_NAME = "family_name";
    public static final String LTI_MIDDLE_NAME = "middle_name";
    public static final String LTI_PICTURE = "picture";
    public static final String LTI_EMAIL = "email";
    public static final String LTI_LOCALE = "locale";
    public static final String LTI_AZP = "azp";
    public static final String LTI_ENDPOINT = "https://purl.imsglobal.org/spec/lti-ags/claim/endpoint";
    public static final String LTI_ENDPOINT_SCOPE = "scope";
    public static final String LTI_ENDPOINT_LINEITEMS = "lineitems";
    public static final String LTI_NAMES_ROLE_SERVICE = "https://purl.imsglobal.org/spec/lti-nrps/claim/namesroleservice";
    public static final String LTI_NAMES_ROLE_SERVICE_CONTEXT = "context_memberships_url";
    public static final String LTI_NAMES_ROLE_SERVICE_VERSIONS = "service_versions";

    // Platform Notification Service - the notice JWT's own claim identifying which notice type it
    // is (e.g. {"type": "LtiContextCopyNotice"}), distinct from the launch-time claim a platform
    // uses to advertise PNS support/available notice types
    public static final String LTI_NOTICE = "https://purl.imsglobal.org/spec/lti/claim/notice";
    public static final String LTI_NOTICE_TYPE = "type";
    public static final String LTI_NOTICE_TYPE_COURSE_COPY = "LtiContextCopyNotice";

    // Platform Notification Service - on an LtiContextCopyNotice, the array of LTI Context ids
    // the notice's own (destination) context was copied FROM. Per Canvas's own docs, a plain
    // array of context-id strings (not objects), currently always a single element in practice
    // but modeled as an array there too, so this is read as a list rather than assuming one.
    public static final String LTI_ORIGIN_CONTEXTS = "https://purl.imsglobal.org/spec/lti/claim/origin_contexts";

    public static final String LTI_CALIPER_ENDPOINT_SERVICE = "https://purl.imsglobal.org/spec/lti-ces/claim/caliper-endpoint-service";
    public static final String LTI_CALIPER_ENDPOINT_SERVICE_SCOPES = "scopes";
    public static final String LTI_CALIPER_ENDPOINT_SERVICE_URL = "caliper_endpoint_url";
    public static final String LTI_CALIPER_ENDPOINT_SERVICE_SESSION_ID = "caliper_federated_session_id";

    public static final String LTI_11_LEGACY_USER_ID = "https://purl.imsglobal.org/spec/lti/claim/lti11_legacy_user_id";
    public static final String LTI_NONCE = "nonce";

    public static final String LTI_CONSUMER_KEY = "oauth_consumer_key";

    public static final String LTI_MESSAGE_TYPE_RESOURCE_LINK = "LtiResourceLinkRequest";
    public static final String LTI_MESSAGE_TYPE_DEEP_LINKING = "LtiDeepLinkingRequest";
    public static final String LTI_MESSAGE_TYPE_DEEP_LINKING_RESPONSE = "LtiDeepLinkingResponse";
    public static final String LTI_VERSION_3 = "1.3.0";
    public static final String LTI_TARGET_LINK_URI = "https://purl.imsglobal.org/spec/lti/claim/target_link_uri";

    public static final String DEEP_LINKING_SETTINGS = "https://purl.imsglobal.org/spec/lti-dl/claim/deep_linking_settings";
    public static final String DEEP_LINK_RETURN_URL = "deep_link_return_url";
    public static final String DEEP_LINK_ACCEPT_TYPES = "accept_types";
    public static final String DEEP_LINK_ACCEPT_MEDIA_TYPES = "accept_media_types";
    public static final String DEEP_LINK_DOCUMENT_TARGETS = "accept_presentation_document_targets";
    public static final String DEEP_LINK_ACCEPT_MULTIPLE = "accept_multiple";
    public static final String DEEP_LINK_AUTO_CREATE = "auto_create";
    public static final String DEEP_LINK_TITLE = "title";
    public static final String DEEP_LINK_TEXT = "text";
    public static final String DEEP_LINK_DATA = "data";
    public static final String DEEP_LINK_LTIRESOURCELINK = "ltiResourceLink";
    public static final String DEEP_LINK_TYPE = "type";
    public static final String DEEP_LINK_URL = "url";

    public static final String KID = "kid";
    public static final String ALG = "alg";
    public static final String TYP = "typ";
    public static final String JWT = "JWT";
    public static final String RS256 = "RS256";

    public static final String AUD = "aud";
    public static final String ISS = "iss";
    public static final String SUB = "sub";
    public static final String JTI = "jti";

    //CANVAS LTI EXTENSIONS
    public static final String CANVAS_PRODUCT_FAMILY_CODE = "canvas";
    public static final String CANVAS_PLATFORM = "canvas.instructure.com";
    public static final String CANVAS_PLACEMENT_COURSE_NAVIGATION = "course_navigation";
    public static final String CANVAS_PRIVACY_LEVEL = "https://canvas.instructure.com/lti/privacy_level";
    public static final String CANVAS_PRIVACY_LEVEL_PUBLIC = "public";
    public static final String CANVAS_SCOPE_ACCOUNT_LOOKUP = "https://canvas.instructure.com/lti/account_lookup/scope/show";
    // in Canvas's platform configuration: which school (root account) is registering
    public static final String CANVAS_ACCOUNT_NAME = "https://canvas.instructure.com/lti/account_name";
    public static final String CANVAS_ACCOUNT_LTI_GUID = "https://canvas.instructure.com/lti/account_lti_guid";
    public static final String CANVAS_ACCOUNT_DOMAIN = "https://canvas.instructure.com/lti/account_domain";
    // Canvas's extension on an AGS score (e.g. new_submission, submitted_at)
    public static final String CANVAS_SUBMISSION = "https://canvas.instructure.com/lti/submission";

    //OIDC LOGIN AND LAUNCH (third party initiated login, and the authentication response)
    public static final String OIDC_ISS = "iss";
    public static final String OIDC_LOGIN_HINT = "login_hint";
    public static final String OIDC_TARGET_LINK_URI = "target_link_uri";
    public static final String OIDC_LTI_MESSAGE_HINT = "lti_message_hint";
    public static final String OIDC_CLIENT_ID = "client_id";
    public static final String OIDC_LTI_DEPLOYMENT_ID = "lti_deployment_id";
    public static final String OIDC_NONCE = "nonce";
    public static final String OIDC_PROMPT = "prompt";
    public static final String OIDC_PROMPT_NONE = "none";
    public static final String OIDC_REDIRECT_URI = "redirect_uri";
    public static final String OIDC_RESPONSE_MODE = "response_mode";
    public static final String OIDC_RESPONSE_MODE_FORM_POST = "form_post";
    public static final String OIDC_RESPONSE_TYPE = "response_type";
    public static final String OIDC_SCOPE = "scope";
    public static final String OIDC_SCOPE_OPENID = "openid";
    public static final String OIDC_STATE = "state";
    public static final String OIDC_ID_TOKEN = "id_token";

    //OAUTH 2 CLIENT CREDENTIALS (service access tokens)
    public static final String OAUTH_GRANT_TYPE = "grant_type";
    public static final String OAUTH_GRANT_TYPE_CLIENT_CREDENTIALS = "client_credentials";
    public static final String OAUTH_GRANT_TYPE_IMPLICIT = "implicit";
    public static final String OAUTH_CLIENT_ASSERTION_TYPE = "client_assertion_type";
    public static final String OAUTH_CLIENT_ASSERTION_TYPE_JWT_BEARER = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";
    public static final String OAUTH_CLIENT_ASSERTION = "client_assertion";
    public static final String OAUTH_SCOPE = "scope";
    public static final String OAUTH_TOKEN_ENDPOINT_AUTH_PRIVATE_KEY_JWT = "private_key_jwt";

    //SCOPES
    public static final String LTI_SCOPE_AGS_LINEITEM = "https://purl.imsglobal.org/spec/lti-ags/scope/lineitem";
    public static final String LTI_SCOPE_AGS_LINEITEM_READONLY = "https://purl.imsglobal.org/spec/lti-ags/scope/lineitem.readonly";
    public static final String LTI_SCOPE_AGS_RESULT_READONLY = "https://purl.imsglobal.org/spec/lti-ags/scope/result.readonly";
    public static final String LTI_SCOPE_AGS_SCORE = "https://purl.imsglobal.org/spec/lti-ags/scope/score";
    public static final String LTI_SCOPE_NRPS_MEMBERSHIP_READONLY = "https://purl.imsglobal.org/spec/lti-nrps/scope/contextmembership.readonly";
    public static final String LTI_SCOPE_REGISTRATION = "https://purl.imsglobal.org/spec/lti-reg/scope/registration";
    public static final String LTI_SCOPE_NOTICE_HANDLERS = "https://purl.imsglobal.org/spec/lti/scope/noticehandlers";

    //Dynamic Registration
    public static final String REGISTRATION_TOKEN = "registration_token";
    public static final String REGISTRATION_OPENID_CONFIGURATION = "openid_configuration";
    public static final String REGISTRATION_APPLICATION_TYPE_WEB = "web";
    public static final String REGISTRATION_PLATFORM_CONFIGURATION = "https://purl.imsglobal.org/spec/lti-platform-configuration";
    public static final String REGISTRATION_TOOL_CONFIGURATION = "https://purl.imsglobal.org/spec/lti-tool-configuration";
    public static final String REGISTRATION_APPLICATION_TYPE = "application_type";
    public static final String REGISTRATION_CLIENT_ID = "client_id";
    public static final String REGISTRATION_CLIENT_NAME = "client_name";
    public static final String REGISTRATION_GRANT_TYPES = "grant_types";
    public static final String REGISTRATION_RESPONSE_TYPES = "response_types";
    public static final String REGISTRATION_REDIRECT_URIS = "redirect_uris";
    public static final String REGISTRATION_INITIATE_LOGIN_URI = "initiate_login_uri";
    public static final String REGISTRATION_JWKS_URI = "jwks_uri";
    public static final String REGISTRATION_TOKEN_ENDPOINT_AUTH_METHOD = "token_endpoint_auth_method";
    public static final String REGISTRATION_SCOPE = "scope";
    // inside REGISTRATION_TOOL_CONFIGURATION
    public static final String TOOL_CONFIGURATION_DOMAIN = "domain";
    public static final String TOOL_CONFIGURATION_DESCRIPTION = "description";
    public static final String TOOL_CONFIGURATION_TARGET_LINK_URI = "target_link_uri";
    public static final String TOOL_CONFIGURATION_CUSTOM_PARAMETERS = "custom_parameters";
    public static final String TOOL_CONFIGURATION_CLAIMS = "claims";
    public static final String TOOL_CONFIGURATION_MESSAGES = "messages";
    public static final String TOOL_CONFIGURATION_DEPLOYMENT_ID = "deployment_id";
    // each of TOOL_CONFIGURATION_MESSAGES
    public static final String TOOL_MESSAGE_TYPE = "type";
    public static final String TOOL_MESSAGE_TARGET_LINK_URI = "target_link_uri";
    public static final String TOOL_MESSAGE_LABEL = "label";
    public static final String TOOL_MESSAGE_PLACEMENTS = "placements";
    // session and model attribute names, not LTI values
    public static final String PLATFORM_CONFIGURATION = "platform_configuration";
    public static final String TOOL_CONFIGURATION = "tool_configuration";

}
