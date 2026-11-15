package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * A transit vehicle (bus or train), stored in the {@code vehicle} table.
 * <p>
 * Equality is based on the id only, so an unsaved instance (null id) is only equal to itself.
 */
@Entity
@Table(name = "vehicle")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Vehicle {

    /** Primary key: the vehicle id from the GTFS feed. Assigned by the caller. */
    @Id
    private String id;

    /** License plate of the vehicle. Required. */
    @Column(name = "license_plate", nullable = false)
    private String licensePlate;

    /** Optional free-text description. */
    private String description;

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
        if (!(o instanceof Vehicle other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
