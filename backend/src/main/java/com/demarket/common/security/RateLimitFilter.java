package com.demarket.common.security;

import com.demarket.common.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed-window rate limiter per client IP. Sensitive endpoints (login, registration, OTP, password reset)
 * use a much lower budget. For multi-instance deployments swap the in-memory map for Redis.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MS = 60_000L;

    private record Window(long start, AtomicInteger count) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AppProperties props;

    public RateLimitFilter(AppProperties props) {
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !props.getRateLimit().isEnabled() || uri.startsWith("/actuator") || uri.startsWith("/media/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean sensitive = request.getRequestURI().startsWith("/api/v1/auth/") && !"GET".equals(request.getMethod());
        int limit = sensitive ? props.getRateLimit().getAuthPerMinute() : props.getRateLimit().getDefaultPerMinute();
        String key = request.getRemoteAddr() + (sensitive ? "|auth" : "|api");
        long now = System.currentTimeMillis();

        Window w = windows.compute(key, (k, old) ->
                old == null || now - old.start() >= WINDOW_MS ? new Window(now, new AtomicInteger(1)) : bump(old));
        if (w.count().get() > limit) {
            long retry = Math.max(1, (WINDOW_MS - (now - w.start())) / 1000);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retry));
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Please try again shortly.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static Window bump(Window w) {
        w.count().incrementAndGet();
        return w;
    }

    @Scheduled(fixedDelay = 120_000)
    void evictExpired() {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(e -> now - e.getValue().start() >= WINDOW_MS);
    }
}
