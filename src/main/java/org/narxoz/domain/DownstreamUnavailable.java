package org.narxoz.domain;

/**
 * The budget service did not answer in time, refused the connection, or said 429 / 5xx.
 * Meaning: "try later". On approve this is 503 DOWNSTREAM and the row stays DRAFT.
 */
public class DownstreamUnavailable extends RuntimeException {
    public DownstreamUnavailable(String message) {
        super(message);
    }
}
