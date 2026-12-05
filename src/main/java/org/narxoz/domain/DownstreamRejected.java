package org.narxoz.domain;

/**
 * The budget service answered 4xx (other than 429): it rejected the request we sent.
 * Meaning: "a retry will not help". On approve this is 422 DOWNSTREAM_REJECTED and the row stays DRAFT.
 */
public class DownstreamRejected extends RuntimeException {
    public DownstreamRejected(String message) {
        super(message);
    }
}
