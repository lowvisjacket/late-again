package io.github.lowvisjacket.lateagain.config;

import io.github.lowvisjacket.lateagain.logic.util.ClientKey;
import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A per-client token-bucket rate limit on {@code /api/**}, as an in-app backstop against floods
 * (the reverse proxy should remain the authoritative limiter). Each client refills
 * {@value TransitConstants#API_RATE_PER_SECOND} tokens/second and may bank up to
 * {@value TransitConstants#API_RATE_BURST}; over budget gets 429 with a Retry-After.
 * <p>
 * Static assets, the page, and {@code /actuator/**} (health checks) are not limited.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    /** Cap on tracked clients so the map itself cannot be grown without bound. */
    private static final int MAX_CLIENTS = 20_000;
    private static final long IDLE_NANOS = 600_000_000_000L; // 10 minutes

    private static final class Bucket {
        double tokens = TransitConstants.API_RATE_BURST;
        long lastNanos = System.nanoTime();
    }

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (allow(ClientKey.of(request))) {
            filterChain.doFilter(request, response);
        } else {
            response.setStatus(429);
            response.setHeader("Retry-After", "1");
            response.setContentType("text/plain");
            response.getWriter().write("Too many requests");
        }
    }

    private boolean allow(String key) {
        if (buckets.size() > MAX_CLIENTS) {
            long now = System.nanoTime();
            buckets.entrySet().removeIf(e -> now - e.getValue().lastNanos > IDLE_NANOS);
        }
        Bucket b = buckets.computeIfAbsent(key, k -> new Bucket());
        synchronized (b) {
            long now = System.nanoTime();
            double elapsedSeconds = (now - b.lastNanos) / 1_000_000_000.0;
            b.lastNanos = now;
            b.tokens = Math.min(TransitConstants.API_RATE_BURST,
                    b.tokens + elapsedSeconds * TransitConstants.API_RATE_PER_SECOND);
            if (b.tokens >= 1.0) {
                b.tokens -= 1.0;
                return true;
            }
            return false;
        }
    }
}
