package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.ProblemDetails;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data repository for {@link ProblemDetails} rows, keyed by their UUID.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface ProblemDetailsRepository extends JpaRepository<ProblemDetails, UUID> {
}
