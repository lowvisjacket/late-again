package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.AlertMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link AlertMessage} rows, keyed by their string id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface AlertMessageRepository extends JpaRepository<AlertMessage, String> {
}
