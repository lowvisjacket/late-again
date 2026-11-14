package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.entity.RouteShapeId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data repository for {@link RouteShape} rows, keyed by route id plus shape id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface RouteShapeRepository extends JpaRepository<RouteShape, RouteShapeId> {

    /** All shapes of one route. */
    List<RouteShape> findByIdRouteId(String routeId);

    /** All routes that use one shape. */
    List<RouteShape> findByIdShapeId(String shapeId);
}
