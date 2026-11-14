package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A direction of travel on one route, stored in the {@code direction} table.
 * The key is (route_id, direction_id) and is assigned, since names differ per route.
 */
@Entity
@Table(name = "direction")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Direction {

    /** Composite primary key: route id + direction id. Assigned, not generated. */
    @EmbeddedId
    private DirectionId id;

    /** Direction name, for example "Northbound". */
    @Column(name = "direction_name")
    private String directionName;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Direction other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
