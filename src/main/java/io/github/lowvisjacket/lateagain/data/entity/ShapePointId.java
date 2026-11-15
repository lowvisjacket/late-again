package io.github.lowvisjacket.lateagain.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Composite primary key of {@link ShapePoint}: which shape, and the point's position in it. */
@Embeddable
@Getter
@Setter
@ToString
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public class ShapePointId implements Serializable {

    /** Shape id from the feed (shapes.txt shape_id). */
    @Column(name = "shape_id", nullable = false)
    private String shapeId;

    /** Order of the point along the shape, ascending (shape_pt_sequence). */
    @Column(name = "sequence", nullable = false)
    private Integer sequence;
}
