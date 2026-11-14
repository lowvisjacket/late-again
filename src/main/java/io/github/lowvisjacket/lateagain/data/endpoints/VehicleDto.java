package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;

/** A vehicle's latest position as sent to the map. {@code time} is epoch seconds. */
public record VehicleDto(String vehicleId, String routeId, String tripId, Integer directionId, String direction,
                         Double latitude, Double longitude, Float bearing, Float speed, Long time) {

    public static VehicleDto from(VehiclePositionView v) {
        return new VehicleDto(v.getVehicleId(), v.getRouteId(), v.getTripId(), v.getDirectionId(), v.getDirection(),
                v.getLatitude(), v.getLongitude(), v.getBearing(), v.getSpeed(), v.getTime());
    }
}
