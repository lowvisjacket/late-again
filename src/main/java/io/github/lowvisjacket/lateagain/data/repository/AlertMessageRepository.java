package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.AlertMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Spring Data repository for {@link AlertMessage} rows, keyed by their generated UUID.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface AlertMessageRepository extends JpaRepository<AlertMessage, UUID> {
}
