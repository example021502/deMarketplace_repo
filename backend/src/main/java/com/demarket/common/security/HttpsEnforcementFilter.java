package com.demarket.common.security;

import com.demarket.common.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Refuses any request that is not HTTPS. Behind a TLS-terminating proxy the scheme is taken from
 * {@code X-Forwarded-Proto} (server.forward-headers-strategy=native). Load-balancer health probes are exempt.
 */
public class HttpsEnforcementFilter extends OncePerRequestFilter {

    private final AppProperties props;

    public HttpsEnforcementFilter(AppProperties props) {
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !props.getSecurity().isRequireHttps()
                || request.getRequestURI().startsWith("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.isSecure()) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":403,\"code\":\"HTTPS_REQUIRED\",\"message\":\"This API is only available over HTTPS.\"}");
    }
}
