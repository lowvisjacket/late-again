package io.github.lowvisjacket.lateagain.data.repository;

/**
 * One row of the leaderboard query: the delay samples of one route, summarised for one filter.
 * <p>
 * {@code period} is "am", "midday", "pm" or "evening", or null for the whole day.
 * {@code weekend} is true for Saturday and Sunday, false for weekdays, or null for every day.
 */
public interface RouteDelaySummary {
    String getRouteId();
    String getPeriod();
    Boolean getWeekend();
    Long getSamples();
    Long getOnTime();
    Double getMedianSeconds();
    Double getAverageSeconds();
    Double getSpreadSeconds();
}
