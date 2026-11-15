package io.github.lowvisjacket.lateagain.data.repository;

/** One row of {@link LocationRepository#findLatestPerVehicle}: a vehicle's most recent position. */
public interface VehiclePositionView {
    String getVehicleId();
    String getRouteId();
    String getTripId();
    Integer getDirectionId();
    String getDirection();
    Double getLatitude();
    Double getLongitude();
    Float getBearing();
    Float getSpeed();
    /** Epoch seconds of the position report. */
    Long getTime();
}
