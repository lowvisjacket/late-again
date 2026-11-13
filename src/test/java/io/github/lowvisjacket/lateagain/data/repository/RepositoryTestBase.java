package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

/**
 * Shared setup for repository tests.
 * <p>
 * Runs against a real Postgres from Testcontainers (Docker must be running). Flyway applies
 * the migrations, and {@code ddl-auto=validate} makes Hibernate fail fast if an entity does
 * not match the migrated schema. Each test runs in a transaction that is rolled back.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
abstract class RepositoryTestBase {

    @Autowired
    protected TestEntityManager em;

    /** Writes pending changes and empties the persistence context, so the next read hits the database. */
    protected void flushAndClear() {
        em.flush();
        em.clear();
    }
}
