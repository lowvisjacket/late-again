package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Composite primary key of {@link Direction}: a route and one of its directions. */
@Embeddable
@Getter
@Setter
@ToString
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class DirectionId implements Serializable {

    /** Route the direction belongs to. Direction names differ per route. */
    @Column(name = "route_id", nullable = false)
    private String routeId;

    /** Direction id (0 or 1 in GTFS). */
    @Column(name = "direction_id", nullable = false)
    private Integer directionId;
}
