package io.github.lowvisjacket.lateagain.logic.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Best-effort identity of a caller, for per-client limits. Honours the first {@code X-Forwarded-For}
 * hop (the one the reverse proxy sets) when present, otherwise the socket address.
 * <p>
 * Note: {@code X-Forwarded-For} can be spoofed unless a trusted proxy overwrites it, so in-app limits
 * keyed on this are a backstop; the reverse proxy (nginx) should remain the authoritative limiter.
 */
public final class ClientKey {

    private ClientKey() {}

    public static String of(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int comma = xff.indexOf(',');
            return (comma >= 0 ? xff.substring(0, comma) : xff).trim();
        }
        String addr = request.getRemoteAddr();
        return addr == null || addr.isBlank() ? "unknown" : addr;
    }
}
