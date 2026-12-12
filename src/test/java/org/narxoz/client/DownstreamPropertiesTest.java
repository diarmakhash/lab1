package org.narxoz.client;

import org.junit.jupiter.api.Test;
import org.narxoz.config.Application;
import org.narxoz.domain.BudgetCheck;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * The dev profile binds app.downstream from yaml. No socket is opened to port 9090:
 * this only proves the values come from configuration, not from a Java string.
 * Lab 6: dev still says 2s. The 200ms value lives only in HttpBudgetCheckTest.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("dev")
class DownstreamPropertiesTest {

    @Autowired
    private DownstreamProperties downstream;

    @Autowired
    private BudgetCheck budget;

    @Test
    void devProfileBindsBaseUrlAndTimeout() {
        assertEquals(URI.create("http://localhost:9090"), downstream.baseUrl());
        assertEquals(Duration.ofSeconds(2), downstream.timeout());
    }

    @Test
    void theBudgetPortIsTheHttpAdapter() {
        assertInstanceOf(HttpBudgetCheck.class, budget);
    }
}
