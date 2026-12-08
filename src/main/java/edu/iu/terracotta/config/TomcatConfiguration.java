package edu.iu.terracotta.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

/**
 * Loads tomcat.properties, Terracotta's Tomcat settings. They're kept out of application.yml
 * because servers start with --spring.config.location, which replaces application.yml.
 */
@Configuration
@PropertySource("classpath:tomcat.properties")
public class TomcatConfiguration {

}
