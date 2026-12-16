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

    private TransitConstants() {}
}
