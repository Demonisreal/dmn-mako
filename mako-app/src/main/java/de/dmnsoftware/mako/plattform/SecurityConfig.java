package de.dmnsoftware.mako.plattform;

import de.dmnsoftware.mako.plattform.mandant.Mandantenfilter;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.info.InfoEndpoint;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfig {

  private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

  private final String issuer;
  private final boolean schnittstelleOffen;

  SecurityConfig(
      @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
      Environment umgebung) {
    this.issuer = issuer;
    this.schnittstelleOffen = umgebung.matchesProfiles("local");
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    return http.authorizeHttpRequests(
            requests -> {
              requests
                  .requestMatchers(EndpointRequest.to(HealthEndpoint.class, InfoEndpoint.class))
                  .permitAll();
              var schnittstelle = requests.requestMatchers("/v3/api-docs", "/v3/api-docs.yaml");
              if (schnittstelleOffen) {
                schnittstelle.permitAll();
              } else {
                schnittstelle.authenticated();
              }
              requests.requestMatchers("/api/vertrieb/**").authenticated().anyRequest().denyAll();
            })
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .oauth2ResourceServer(server ->
            server
                .authenticationEntryPoint(ohneDetails())
                .protectedResourceMetadata(metadata ->
                    metadata.protectedResourceMetadataCustomizer(builder ->
                        builder
                            .authorizationServer(issuer)
                            .tlsClientCertificateBoundAccessTokens(false)))
                .jwt(Customizer.withDefaults()))
        .addFilterAfter(new Mandantenfilter(), BearerTokenAuthenticationFilter.class)
        .build();
  }

  @Bean
  OAuth2TokenValidator<Jwt> issuerUndAblauf() {
    var ablauf = new JwtTimestampValidator();
    ablauf.setAllowEmptyExpiryClaim(false);
    return new DelegatingOAuth2TokenValidator<>(new JwtIssuerValidator(issuer), ablauf);
  }

  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(new RollenKonverter());
    return converter;
  }

  private static AuthenticationEntryPoint ohneDetails() {
    return (request, response, exception) -> {
      log.debug("Anfrage ohne gültiges Token abgewiesen: {}", exception.getMessage());
      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    };
  }
}
