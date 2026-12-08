package edu.iu.terracotta.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TomcatConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner().withUserConfiguration(TomcatConfiguration.class);

    @Test
    void testAcceptsMoreLocalesThanTomcatsDefault() {
        contextRunner.run(context -> assertEquals(50, context.getEnvironment().getProperty("server.tomcat.max-locale-count", Integer.class)));
    }

    @Test
    void testAllowsLargerRequestHeadersThanTomcatsDefault() {
        contextRunner.run(context -> assertEquals("32KB", context.getEnvironment().getProperty("server.max-http-request-header-size")));
    }

    @Test
    void testAServersOwnConfigWins() {
        contextRunner
            .withPropertyValues("server.tomcat.max-locale-count=20")
            .run(context -> assertEquals(20, context.getEnvironment().getProperty("server.tomcat.max-locale-count", Integer.class)));
    }

}
