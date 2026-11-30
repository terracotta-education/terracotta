package edu.iu.terracotta.config;

import java.util.Objects;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * The OpenAPI description of the REST API (/api/**), shown in Swagger UI at
 * /config/swagger-ui.html. Both sit under /config, so only the admin can open them (see
 * WebSecurityConfig). Every API call needs the bearer token Terracotta issues at the end of an
 * LTI launch, so the description marks all of them with that scheme; Authorize in Swagger UI
 * takes the token.
 *
 * The paths and other springdoc settings are in springdoc.properties, loaded here rather than
 * from application.yml: servers start with --spring.config.location, which replaces
 * application.yml, and without these settings springdoc would serve its default paths outside
 * /config, without the admin login.
 */
@Configuration
@PropertySource("classpath:springdoc.properties")
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    OpenAPI terracottaOpenApi() {
        return new OpenAPI()
            .info(
                new Info()
                    .title("Terracotta API")
                    .description("The REST API the Terracotta app calls. Each request needs the API token from an LTI launch, and acts as the user and course of that launch.")
                    .version(Objects.toString(getClass().getPackage().getImplementationVersion(), "development"))
            )
            .components(
                new Components()
                    .addSecuritySchemes(
                        BEARER_SCHEME,
                        new SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT")
                            .description("The API token from an LTI launch (the app keeps it in its session).")
                    )
            )
            .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }

}
