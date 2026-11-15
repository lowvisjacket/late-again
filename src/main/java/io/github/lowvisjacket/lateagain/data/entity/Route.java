package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * A transit route (for example "METRO Blue Line"), stored in the {@code route} table.
 * <p>
 * The id is assigned by the feed, not generated, so it must be set before saving.
 */
@Entity
@Table(name = "route")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Route {

    /** Route id from the feed. Assigned, not generated. */
    @Id
    private String id;

    /** Id of the agency that runs the route. Required (no foreign key in the schema). */
    @Column(name = "agency_id", nullable = false)
    private Integer agencyId;

    /** Human-readable route label. Required. */
    @Column(name = "route_label", nullable = false)
    private String routeLabel;

    /** When the row was inserted. Set by Hibernate, never updated. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** When the row was last changed. Set by Hibernate on every update. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Route other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
