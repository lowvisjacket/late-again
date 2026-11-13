package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Departure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data repository for {@link Departure} rows, keyed by their generated UUID.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface DepartureRepository extends JpaRepository<Departure, UUID> {
}
