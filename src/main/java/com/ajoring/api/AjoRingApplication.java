package com.ajoring.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the AjoRing cooperative microfinance banking API.
 *
 * <p>This is a modular monolith: one deployable application with strict module
 * boundaries (see docs/BACKEND_BLUEPRINT.md). Each feature module lives in its
 * own package under {@code com.ajoring.api}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AjoRingApplication {

    public static void main(String[] args) {
        SpringApplication.run(AjoRingApplication.class, args);
    }
}
