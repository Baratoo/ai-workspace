package dev.aiworkspace.shared;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Aceita somente chamadas da camada desktop.
 *
 * <p>O token autentica; a checagem de Host impede DNS rebinding; e qualquer Origin indica um
 * navegador, que nunca é um cliente legítimo desta API.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class LocalApiSecurityFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final ApiToken token;

    LocalApiSecurityFilter(ApiToken token) {
        this.token = token;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var expectedHost = "127.0.0.1:" + request.getLocalPort();
        if (!expectedHost.equals(request.getHeader(HttpHeaders.HOST))
                || request.getHeader(HttpHeaders.ORIGIN) != null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        var authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null
                || !authorization.startsWith(BEARER)
                || !token.matches(authorization.substring(BEARER.length()))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(request, response);
    }
}
