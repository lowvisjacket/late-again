package io.github.lowvisjacket.lateagain.logic.util;

import java.time.Duration;

/** Values shared across the app, so each one is changed in one place. */
public final class TransitConstants {

    /** A vehicle counts as live if it reported within this many seconds. */
    public static final long LIVE_SECONDS = 60;

    /** Local time zone for the rankings, and the default for a timetable that names none. */
    public static final String TIME_ZONE = "America/Chicago";

    /** How long a heatmap answer is reused, by the server and the browser. */
    public static final Duration HEATMAP_CACHE_FOR = Duration.ofMinutes(1);

    /**
     * Largest latitude or longitude span {@code /stops} will serve. Bigger boxes are refused so a single
     * request cannot pull the whole stop table (street-level viewports are a small fraction of this).
     */
    public static final double STOPS_MAX_SPAN_DEGREES = 0.5;

    /** Hard ceiling on how many stops one {@code /stops} response may contain. */
    public static final int STOPS_MAX_RESULTS = 2000;

    /** Most live-vehicle streams open at once across everyone, so the push loop and pool stay bounded. */
    public static final int STREAM_MAX_SUBSCRIBERS = 500;

    /** Most streams a single client may hold open at once. */
    public static final int STREAM_MAX_PER_CLIENT = 4;

    /** A stream is closed after this long and the browser reconnects, so dead or idle streams cannot pile up. */
    public static final Duration STREAM_TIMEOUT = Duration.ofMinutes(30);

    /** Per-client API budget: tokens added per second, and the most that can bank up for a burst. */
    public static final double API_RATE_PER_SECOND = 20.0;
    public static final int API_RATE_BURST = 40;

    private TransitConstants() {}
}
