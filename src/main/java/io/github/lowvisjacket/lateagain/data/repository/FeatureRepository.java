package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Feature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link Feature} rows, keyed by their string id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface FeatureRepository extends JpaRepository<Feature, String> {
}
