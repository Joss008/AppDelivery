package com.delivery.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_BUCKETS = 10_000;
    private static final int LOGIN_MAX_REQUESTS = 8;
    private static final long LOGIN_WINDOW_MS = 60_000L;
    private static final int REGISTER_MAX_REQUESTS = 5;
    private static final long REGISTER_WINDOW_MS = 900_000L; // 15 min

    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        int maxRequests;
        long windowMs;
        String bucketPrefix;

        if ("/api/v1/auth/login".equals(path)
                || "/api/v1/pwa/auth/login".equals(path)
                || "/api/v1/auth/repartidor/login".equals(path)) {
            maxRequests = LOGIN_MAX_REQUESTS;
            windowMs = LOGIN_WINDOW_MS;
            bucketPrefix = "login:";
        } else if ("/api/v1/empresas".equals(path)
                && request.getHeader("Authorization") == null) {
            maxRequests = REGISTER_MAX_REQUESTS;
            windowMs = REGISTER_WINDOW_MS;
            bucketPrefix = "register:";
        } else {
            filterChain.doFilter(request, response);
            return;
        }

        long now = System.currentTimeMillis();
        if (counters.size() > MAX_BUCKETS) {
            counters.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
        }

        String clientKey = bucketPrefix + resolverIpCliente(request);
        WindowCounter counter = counters.compute(clientKey, (k, existing) -> {
            if (existing == null || existing.isExpired(now)) {
                return new WindowCounter(now + windowMs, 1);
            }
            existing.increment();
            return existing;
        });

        if (counter.getCount() > maxRequests) {
            long retryAfterSec = Math.max(1L, (counter.getResetAtMs() - now + 999L) / 1000L);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSec));
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(String.format(
                    "{\"timestamp\":\"%s\",\"status\":429,\"error\":\"Too Many Requests\","
                            + "\"message\":\"Demasiados intentos seguidos. Espera %d segundos antes de volver a intentarlo.\"}",
                    Instant.now().toString(),
                    retryAfterSec
            ));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolverIpCliente(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        return addr != null ? addr : "unknown";
    }

    private static final class WindowCounter {
        private final long resetAtMs;
        private int count;

        private WindowCounter(long resetAtMs, int count) {
            this.resetAtMs = resetAtMs;
            this.count = count;
        }

        private synchronized void increment() {
            this.count++;
        }

        private synchronized int getCount() {
            return count;
        }

        private long getResetAtMs() {
            return resetAtMs;
        }

        private boolean isExpired(long nowMs) {
            return nowMs >= resetAtMs;
        }
    }
}
