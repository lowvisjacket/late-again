package io.github.lowvisjacket.lateagain.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Answers 503 Service Unavailable to every request except {@code /actuator/**}
 * until the app is ready, which is after the startup transit data load.
 * <p>
 * Without this, pages and API calls answer 200 with empty data while loading.
 * nginx ({@code proxy_intercept_errors on}) swaps the 503 for its "restarting"
 * page, and the deploy script can still poll {@code /actuator/health}.
 *
 * @since 1.0.2
 * @see ReadinessState
 */
@Component
public class AppNotReadyFilter extends OncePerRequestFilter {

    private final ApplicationAvailability applicationAvailability;

    public AppNotReadyFilter(ApplicationAvailability applicationAvailability) {
        this.applicationAvailability = applicationAvailability;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        if (applicationAvailability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC && !request.getRequestURI().startsWith("/actuator")) {
            response.setStatus(503);
            response.setHeader("Retry-After", "30");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
