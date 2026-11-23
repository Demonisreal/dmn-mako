package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.web.SecurityFilterChain;

class SecurityConfigTest {

  private final WebApplicationContextRunner kontext =
      new WebApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  PropertyPlaceholderAutoConfiguration.class,
                  SecurityAutoConfiguration.class,
                  ServletWebSecurityAutoConfiguration.class,
                  OAuth2ResourceServerAutoConfiguration.class))
          .withUserConfiguration(SecurityConfig.class)
          .withPropertyValues(
              "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:1/certs",
              "spring.security.oauth2.resourceserver.jwt.audiences=mako-app");

  @Test
  void ohneIssuerStartetDieAppNicht() {
    kontext.run(context ->
        assertThat(context)
            .hasFailed()
            .getFailure()
            .rootCause()
            .hasMessageContaining("spring.security.oauth2.resourceserver.jwt.issuer-uri"));
  }

  @Test
  void mitIssuerStartetDieSecurity() {
    kontext
        .withPropertyValues(
            "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8080/realms/mako")
        .run(
            context -> assertThat(context).hasNotFailed().hasSingleBean(SecurityFilterChain.class));
  }
}
