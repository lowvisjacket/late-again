package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.repository.RouteDelaySummary;

/**
 * How reliably one route ran, for one leaderboard filter. Our own summary, never the agency's raw feed.
 *
 * @param period        "am", "midday", "pm" or "evening"; null means the whole day
 * @param weekend       true = Saturday and Sunday, false = weekdays; null means every day
 * @param samples       how many delay samples the numbers are based on
 * @param onTime        how many of those were on time (up to 1 minute early or 5 minutes late)
 * @param medianSeconds the typical delay: half the samples were below it (positive = late)
 * @param spreadSeconds standard deviation of the delay; small means consistent
 */
public record RouteReliabilityDto(String routeId, String period, Boolean weekend, long samples, long onTime,
                                  double medianSeconds, double averageSeconds, double spreadSeconds) {

    public static RouteReliabilityDto from(RouteDelaySummary s) {
        return new RouteReliabilityDto(s.getRouteId(), s.getPeriod(), s.getWeekend(), s.getSamples(), s.getOnTime(),
                orZero(s.getMedianSeconds()), orZero(s.getAverageSeconds()), orZero(s.getSpreadSeconds()));
    }

    private static double orZero(Double value) {
        return value == null ? 0 : value;
    }
}
