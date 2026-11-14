package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Composite primary key of {@link RouteShape}: a route and one of its shapes. */
@Embeddable
@Getter
@Setter
@ToString
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class RouteShapeId implements Serializable {

    /** Route id (trips.txt route_id). Must exist in the {@code route} table. */
    @Column(name = "route_id", nullable = false)
    private String routeId;

    /** Shape id (trips.txt shape_id). Matches {@link ShapePointId#getShapeId()}. */
    @Column(name = "shape_id", nullable = false)
    private String shapeId;
}
