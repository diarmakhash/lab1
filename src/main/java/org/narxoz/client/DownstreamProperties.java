package org.narxoz.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

/**
 * Where the budget service lives, and how long we wait for it.
 * Bound from yaml (app.downstream.*): no URL string lives in Java.
 * Lab 6: the timeout is both the connect timeout and the read timeout of the RestClient.
 */
@ConfigurationProperties(prefix = "app.downstream")
public record DownstreamProperties(URI baseUrl, Duration timeout) {
}
