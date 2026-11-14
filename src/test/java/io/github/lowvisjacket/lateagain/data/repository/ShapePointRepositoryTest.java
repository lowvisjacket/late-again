package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.ShapePoint;
import io.github.lowvisjacket.lateagain.data.entity.ShapePointId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShapePointRepositoryTest extends RepositoryTestBase {

    @Autowired ShapePointRepository shapePoints;

    private static ShapePoint point(String shape, int seq, double lat, double lon) {
        return ShapePoint.builder().id(new ShapePointId(shape, seq)).latitude(lat).longitude(lon).build();
    }

    @Test
    void returnsOnlyThatShapesPointsInSequenceOrder() {
        shapePoints.saveAll(List.of(
                point("s1", 3, 44.3, -93.3), point("s1", 1, 44.1, -93.1),
                point("s2", 1, 45.0, -94.0), point("s1", 2, 44.2, -93.2)));
        flushAndClear();

        assertThat(shapePoints.findByIdShapeIdOrderByIdSequenceAsc("s1"))
                .extracting(p -> p.getId().getSequence())
                .containsExactly(1, 2, 3);
    }

    @Test
    void optionalDistanceRoundTrips() {
        ShapePoint p = point("s1", 1, 44.1, -93.1);
        p.setDistanceTraveled(12.5);
        shapePoints.saveAndFlush(p);
        flushAndClear();

        assertThat(shapePoints.findById(new ShapePointId("s1", 1)).orElseThrow().getDistanceTraveled()).isEqualTo(12.5);
    }

    @Test
    void outOfRangeCoordinatesAreRejected() {
        assertThatThrownBy(() -> shapePoints.saveAndFlush(point("s1", 1, 91.0, 0.0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeSequenceIsRejected() {
        assertThatThrownBy(() -> shapePoints.saveAndFlush(point("s1", -1, 44.0, -93.0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
