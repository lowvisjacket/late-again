package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A transit agency, stored in the {@code agency} table. The id is assigned by the feed.
 */
@Entity
@Table(name = "agency")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Agency {

    /** Agency id from the feed. Assigned, not generated. */
    @Id
    @Column(name = "agency_id")
    private Integer agencyId;

    /** Agency display name. */
    @Column(name = "agency_name")
    private String agencyName;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Agency other)) return false;
        return agencyId != null && agencyId.equals(other.getAgencyId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
