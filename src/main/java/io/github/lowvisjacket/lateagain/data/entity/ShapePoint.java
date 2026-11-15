package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * One point of a route shape (a row of GTFS shapes.txt), stored in the {@code shape_point} table.
 * <p>
 * Draw a route line by loading all points with the same shape id, ordered by sequence.
 * The id is assigned from the feed, not generated.
 */
@Entity
@Table(name = "shape_point")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShapePoint {

    /** Shape id plus sequence. Assigned, not generated. */
    @EmbeddedId
    private ShapePointId id;

    /** Latitude in degrees, -90 to 90. Required. */
    @Column(nullable = false)
    private Double latitude;

    /** Longitude in degrees, -180 to 180. Required. */
    @Column(nullable = false)
    private Double longitude;

    /** Distance along the shape from its first point (shape_dist_traveled), 0 or more. Optional. */
    @Column(name = "distance_traveled")
    private Double distanceTraveled;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ShapePoint other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
