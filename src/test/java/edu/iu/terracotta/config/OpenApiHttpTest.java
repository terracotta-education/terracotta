package edu.iu.terracotta.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.ResponseErrorHandler;
import org.springframework.web.client.RestTemplate;

import edu.iu.Terracotta;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The REST API's OpenAPI description and Swagger UI, over real HTTP: both are behind the admin
 * login, and the description covers only /api/**, with the bearer token scheme. The springdoc
 * settings come from springdoc.properties, not application.yml, which the servers replace with
 * their own settings file.
 */
@SpringBootTest(
    classes = Terracotta.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "server.ssl.enabled=false",
        "aws.enabled=false",
        "lti13.demoMode=false",
        "terracotta.admin.user=docs-admin",
        "terracotta.admin.password=docs-admin-password",
        // an isolated in-memory database - this test must never touch a real one
        "spring.datasource.url=jdbc:h2:mem:open-api-http-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=sa",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
@ActiveProfiles("test")
class OpenApiHttpTest {

    private static KeyPair keyPair;

    @LocalServerPort private int port;

    private final RestTemplate restTemplate = new RestTemplate(new JdkClientHttpRequestFactory());

    {
        restTemplate.setErrorHandler(new ResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) {
                return false;
            }
        });
    }

    @BeforeAll
    static void generateKeyPair() throws GeneralSecurityException {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        keyPair = keyPairGenerator.generateKeyPair();
    }

    @DynamicPropertySource
    static void registerSigningKeys(DynamicPropertyRegistry registry) {
        registry.add("oicd.privatekey", () -> pem("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
        registry.add("oicd.publickey", () -> pem("PUBLIC KEY", keyPair.getPublic().getEncoded()));
    }

    private static String pem(String type, byte[] der) {
        String base64 = Base64.getEncoder().encodeToString(der);
        StringBuilder pem = new StringBuilder("-----BEGIN ").append(type).append("-----\n");

        for (int i = 0; i < base64.length(); i += 64) {
            pem.append(base64, i, Math.min(i + 64, base64.length())).append('\n');
        }

        return pem.append("-----END ").append(type).append("-----\n").toString();
    }

    @Test
    void testApiDocsNeedTheAdminLogin() {
        assertEquals(HttpStatus.UNAUTHORIZED, get("/config/api-docs", null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, get("/config/api-docs", "docs-admin:wrong").getStatusCode());
    }

    @Test
    void testApiDocsDescribeOnlyTheApiWithTheBearerScheme() {
        ResponseEntity<String> response = get("/config/api-docs", "docs-admin:docs-admin-password");

        assertEquals(HttpStatus.OK, response.getStatusCode());

        JsonNode docs = JsonMapper.builder().build().readTree(response.getBody());

        assertEquals("Terracotta API", docs.path("info").path("title").asString());
        assertEquals("bearer", docs.path("components").path("securitySchemes").path(OpenApiConfig.BEARER_SCHEME).path("scheme").asString());
        assertTrue(docs.path("security").toString().contains(OpenApiConfig.BEARER_SCHEME));
        assertFalse(docs.path("paths").isEmpty());
        assertTrue(docs.path("paths").propertyNames().stream().allMatch(path -> path.startsWith("/api/")));
        assertTrue(docs.path("paths").has("/api/experiments"));
    }

    @Test
    void testSwaggerUiNeedsTheAdminLogin() {
        assertEquals(HttpStatus.UNAUTHORIZED, get("/config/swagger-ui/index.html", null).getStatusCode());

        ResponseEntity<String> response = get("/config/swagger-ui/index.html", "docs-admin:docs-admin-password");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("swagger-ui"));
    }

    @Test
    void testSwaggerUiPointsAtTheApiDocs() {
        ResponseEntity<String> response = get("/config/api-docs/swagger-config", "docs-admin:docs-admin-password");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("\"url\":\"/config/api-docs\""), response.getBody());
    }

    @Test
    void testSwaggerUiRedirectsToItsPage() {
        ResponseEntity<String> response = get("/config/swagger-ui.html", "docs-admin:docs-admin-password");

        assertEquals(HttpStatus.FOUND, response.getStatusCode());
        assertEquals("/config/swagger-ui/index.html", response.getHeaders().getLocation().getPath());
    }

    // springdoc's own default paths would be outside /config, without the admin login
    @Test
    void testDefaultPathsAreNotServed() {
        assertEquals(HttpStatus.NOT_FOUND, get("/v3/api-docs", null).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, get("/swagger-ui.html", null).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, get("/swagger-ui/index.html", null).getStatusCode());
    }

    private ResponseEntity<String> get(String path, String credentials) {
        HttpHeaders headers = new HttpHeaders();

        if (credentials != null) {
            headers.set(HttpHeaders.AUTHORIZATION, "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
        }

        return restTemplate.exchange("http://localhost:" + port + path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

}
