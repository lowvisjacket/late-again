package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Stop} rows, keyed by the feed's stop id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface StopRepository extends JpaRepository<Stop, Long> {
}
