package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.entity.Route;

/** A route as sent to the map's route picker. The label falls back to the id if the route has none. */
public record RouteDto(String id, String label) {

    public static RouteDto from(Route r) {
        return new RouteDto(r.getId(), r.getRouteLabel() != null ? r.getRouteLabel() : r.getId());
    }
}
