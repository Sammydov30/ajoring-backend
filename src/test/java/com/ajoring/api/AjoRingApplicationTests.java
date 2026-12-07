package com.ajoring.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Smoke test: the full Spring context boots against a real PostgreSQL
 * (Testcontainers), Flyway runs, and Hibernate validates the schema. If this
 * passes, the skeleton is wired correctly end to end.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AjoRingApplicationTests {

    @Test
    void contextLoads() {
    }
}
