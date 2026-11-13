package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A named place (timepoint) identified by a short code, stored in the {@code place} table.
 */
@Entity
@Table(name = "place")
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Place {

    /** Place code from the feed, for example "MAAM". Assigned, not generated. */
    @Id
    @Column(name = "place_code")
    private String placeCode;

    /** Human-readable place name. */
    private String description;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Place other)) return false;
        return placeCode != null && placeCode.equals(other.getPlaceCode());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
