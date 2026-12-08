package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.entity.Stop;

/** A stop as sent to the map. */
public record StopDto(String id, String name, Double latitude, Double longitude) {

    public static StopDto from(Stop s) {
        return new StopDto(s.getStopId(), s.getDescription(), s.getLatitude(), s.getLongitude());
    }
}
