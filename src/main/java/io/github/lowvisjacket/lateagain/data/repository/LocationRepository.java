package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Location;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Location} rows, keyed by their string id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface LocationRepository extends JpaRepository<Location, String> {
}
