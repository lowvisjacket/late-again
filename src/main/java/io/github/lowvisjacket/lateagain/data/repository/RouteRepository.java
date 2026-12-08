package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Route;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data repository for {@link Route} rows, keyed by the feed's route id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface RouteRepository extends JpaRepository<Route, String> {

    List<Route> findByFeed(String feed);
}
