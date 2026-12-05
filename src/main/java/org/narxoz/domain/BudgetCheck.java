package org.narxoz.domain;

/**
 * Outbound port (week 4, now with a real adapter in Lab 6): reserve budget for one purchase request.
 * It is a REQUIRED call: approve happens only after the budget service said yes.
 * Throws DownstreamUnavailable ("try later") or DownstreamRejected ("they refused our request").
 * The HTTP adapter lives in the client package; domain knows nothing about HTTP.
 */
public interface BudgetCheck {
    void reserve(RequestId id, BusinessKey businessKey);
}
