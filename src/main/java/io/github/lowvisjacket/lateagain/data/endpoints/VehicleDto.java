package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;

/**
 * A vehicle's latest position as sent to the map. {@code time} is epoch seconds.
 * {@code delaySeconds} is the agency's estimate at the vehicle's next stop: positive = late,
 * negative = early, 0 = on time, null = no estimate (never treat null as on time).
 */
public record VehicleDto(String vehicleId, String routeId, String tripId, Integer directionId, String direction,
                         Double latitude, Double longitude, Float bearing, Float speed, Long time,
                         Integer delaySeconds) {

    public static VehicleDto from(VehiclePositionView v, Integer delaySeconds) {
        return new VehicleDto(v.getVehicleId(), v.getRouteId(), v.getTripId(), v.getDirectionId(), v.getDirection(),
                v.getLatitude(), v.getLongitude(), v.getBearing(), v.getSpeed(), v.getTime(), delaySeconds);
    }
}
