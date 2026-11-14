package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Links a route to one of its shapes, stored in the {@code route_shape} table.
 * <p>
 * Built from GTFS trips.txt, where many trips repeat the same route and shape, so save each
 * (route, shape) pair once. To draw a route, find its shape ids here, then load the points
 * for each from {@link ShapePoint}. Deleting a route deletes its links.
 * <p>
 * There is no foreign key on the shape id: {@code shape_point} has many rows per shape, so
 * a shape id can't be unique there.
 */
@Entity
@Table(name = "route_shape")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteShape {

    /** Route id plus shape id. Assigned, not generated. */
    @EmbeddedId
    private RouteShapeId id;

    /** Direction the shape is for (0 or 1 in GTFS), if trips.txt says. Optional. */
    @Column(name = "direction_id")
    private Integer directionId;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RouteShape other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
