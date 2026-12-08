package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A physical stop or station, stored in the {@code stop} table.
 * <p>
 * The id is assigned by the feed. The database rejects coordinates outside
 * -90..90 (latitude) and -180..180 (longitude).
 */
@Entity
@Table(name = "stop")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Stop {

    /** Stop id from the feed. Assigned, not generated. */
    @Id
    @Column(name = "stop_id")
    private String stopId;

    /** Latitude in degrees, -90 to 90. Required. */
    @Column(nullable = false)
    private Double latitude;

    /** Longitude in degrees, -180 to 180. Required. */
    @Column(nullable = false)
    private Double longitude;

    /** Optional stop name or description. */
    private String description;

    /** Which agency's feed this came from ({@code late-again.agencies[].id}). Defaults to Metro, like the column. */
    @Builder.Default
    @Column(nullable = false)
    private String feed = "metro";

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Stop other)) return false;
        return stopId != null && stopId.equals(other.getStopId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
