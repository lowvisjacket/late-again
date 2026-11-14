package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.ShapePoint;
import io.github.lowvisjacket.lateagain.data.entity.ShapePointId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data repository for {@link ShapePoint} rows, keyed by shape id plus sequence.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface ShapePointRepository extends JpaRepository<ShapePoint, ShapePointId> {

    /** All points of one shape, in drawing order. */
    List<ShapePoint> findByIdShapeIdOrderByIdSequenceAsc(String shapeId);
}
