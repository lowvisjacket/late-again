package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Direction;
import io.github.lowvisjacket.lateagain.data.entity.DirectionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Direction} rows, keyed by the direction id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface DirectionRepository extends JpaRepository<Direction, DirectionId> {
}
