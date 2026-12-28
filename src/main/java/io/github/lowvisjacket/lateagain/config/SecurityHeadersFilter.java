package io.github.lowvisjacket.lateagain.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Adds baseline security headers to every response. The app serves no user-supplied HTML and has no
 * auth, so these are defence-in-depth: block framing (clickjacking), stop MIME sniffing, and constrain
 * where the page may load resources from.
 * <p>
 * The CSP matches what {@code map.html} actually uses: Leaflet and leaflet.heat from cdnjs, OpenStreetMap
 * tiles, same-origin scripts/styles/XHR/SSE. {@code 'unsafe-inline'} is allowed for styles only, because
 * Leaflet sets inline {@code style} attributes on map elements; no inline scripts are used.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self' https://cdnjs.cloudflare.com",
            "style-src 'self' 'unsafe-inline' https://cdnjs.cloudflare.com",
            "img-src 'self' data: https://tile.openstreetmap.org https://cdnjs.cloudflare.com",
            "connect-src 'self'",
            "font-src 'self' data:",
            "base-uri 'self'",
            "form-action 'self'",
            "object-src 'none'",
            "frame-ancestors 'none'");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy", CSP);
        filterChain.doFilter(request, response);
    }
}
