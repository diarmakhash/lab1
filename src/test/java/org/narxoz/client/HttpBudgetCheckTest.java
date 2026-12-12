package org.narxoz.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.narxoz.domain.BusinessKey;
import org.narxoz.domain.DownstreamRejected;
import org.narxoz.domain.DownstreamUnavailable;
import org.narxoz.domain.RequestId;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lab 6: the adapter against a REAL socket (JDK HttpServer on 127.0.0.1, no extra jar).
 * No Spring context, no PostgreSQL. The 200ms timeout exists only here; dev yaml stays 2s.
 */
class HttpBudgetCheckTest {
    private static final RequestId ID = RequestId.newId();
    private static final BusinessKey KEY = new BusinessKey("PR-19");

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> seenCorrelation = new AtomicReference<>();

    /** Starts a budget service on a free port; every request is counted. */
    private URI start(int status, long sleepMillis) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(HttpBudgetCheck.PATH, ex -> {
            calls.incrementAndGet();
            seenCorrelation.set(ex.getRequestHeaders().getFirst("X-Correlation-Id"));
            ex.getRequestBody().readAllBytes();
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.sendResponseHeaders(status, -1);
            ex.close();
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static HttpBudgetCheck client(URI baseUrl, Duration timeout) {
        RestClient rest = DownstreamClient.downstream(RestClient.builder(), new DownstreamProperties(baseUrl, timeout));
        return new HttpBudgetCheck(rest);
    }

    @AfterEach
    void stop() {
        MDC.clear();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void slowServerTimesOutAt200ms() throws Exception {
        URI url = start(204, 1000); // sleeps one second, then 204
        try {
            long started = System.nanoTime();
            assertThrows(DownstreamUnavailable.class,
                    () -> client(url, Duration.ofMillis(200)).reserve(ID, KEY));
            long tookMs = (System.nanoTime() - started) / 1_000_000;
            assertTrue(tookMs < 900, "gave up after " + tookMs + "ms, not at the 200ms read timeout");
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast503IsUnavailableAndPostedOnce() throws Exception {
        URI url = start(503, 0);
        try {
            assertThrows(DownstreamUnavailable.class, () -> client(url, Duration.ofSeconds(2)).reserve(ID, KEY));
            assertEquals(1, calls.get()); // no retry around the POST
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast429IsUnavailable() throws Exception {
        URI url = start(429, 0);
        try {
            assertThrows(DownstreamUnavailable.class, () -> client(url, Duration.ofSeconds(2)).reserve(ID, KEY));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast400IsRejectedAndPostedOnce() throws Exception {
        URI url = start(400, 0);
        try {
            assertThrows(DownstreamRejected.class, () -> client(url, Duration.ofSeconds(2)).reserve(ID, KEY));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void okAnswerPassesAndCarriesTheCorrelationId() throws Exception {
        URI url = start(204, 0);
        try {
            MDC.put("correlationId", "pr-4421"); // what CorrelationFilter puts there for a real request
            client(url, Duration.ofSeconds(2)).reserve(ID, KEY);
            assertEquals(1, calls.get());
            assertEquals("pr-4421", seenCorrelation.get()); // the outbound POST repeats the same id
        } finally {
            server.stop(0);
        }
    }

    @Test
    void statusMapping() {
        assertTrue(HttpBudgetCheck.map(429) instanceof DownstreamUnavailable);
        assertTrue(HttpBudgetCheck.map(500) instanceof DownstreamUnavailable);
        assertTrue(HttpBudgetCheck.map(504) instanceof DownstreamUnavailable);
        assertTrue(HttpBudgetCheck.map(400) instanceof DownstreamRejected);
        assertTrue(HttpBudgetCheck.map(404) instanceof DownstreamRejected);
        assertTrue(HttpBudgetCheck.map(409) instanceof DownstreamRejected);
    }
}
