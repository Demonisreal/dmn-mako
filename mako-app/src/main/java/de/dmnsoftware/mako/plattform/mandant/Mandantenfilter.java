package de.dmnsoftware.mako.plattform.mandant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

public final class Mandantenfilter extends OncePerRequestFilter {

  private static final Pattern MP_ID = Pattern.compile("[0-9]{13}");

  @Override
  protected boolean shouldNotFilter(HttpServletRequest anfrage) {
    return !anfrage.getRequestURI().startsWith(anfrage.getContextPath() + "/api/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest anfrage, HttpServletResponse antwort, FilterChain kette)
      throws ServletException, IOException {
    if (!(SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken token)) {
      kette.doFilter(anfrage, antwort);
      return;
    }
    var mandant = token.getToken().getClaimAsString("mandant");
    if (mandant == null || !MP_ID.matcher(mandant).matches()) {
      antwort.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }
    try {
      Mandantenkontext.gebunden(
          mandant,
          () -> {
            kette.doFilter(anfrage, antwort);
            return null;
          });
    } catch (ServletException | IOException | RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new ServletException(e);
    }
  }
}
