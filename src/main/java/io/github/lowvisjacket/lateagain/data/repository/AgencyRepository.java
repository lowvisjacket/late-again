package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Agency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Agency} rows, keyed by the feed's agency id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface AgencyRepository extends JpaRepository<Agency, Integer> {
}
