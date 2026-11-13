package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A direction of travel, stored in the {@code direction} table. The id is assigned.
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

    /** Direction id (0 or 1 in GTFS). Assigned, not generated. */
    @Id
    @Column(name = "direction_id")
    private Integer directionId;

    /** Direction name, for example "Northbound". */
    @Column(name = "direction_name")
    private String directionName;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Direction other)) return false;
        return directionId != null && directionId.equals(other.getDirectionId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
