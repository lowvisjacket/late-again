package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Place;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Place} rows, keyed by the place code.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface PlaceRepository extends JpaRepository<Place, String> {
}
