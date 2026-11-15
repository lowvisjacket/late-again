package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Vehicle} rows, keyed by their feed-assigned string id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface VehicleRepository extends JpaRepository<Vehicle, String> {
}
