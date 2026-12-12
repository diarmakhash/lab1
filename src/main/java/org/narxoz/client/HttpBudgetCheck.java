package org.narxoz.client;

import org.narxoz.domain.BudgetCheck;
import org.narxoz.domain.BusinessKey;
import org.narxoz.domain.DownstreamRejected;
import org.narxoz.domain.DownstreamUnavailable;
import org.narxoz.domain.RequestId;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/**
 * HTTP adapter for the BudgetCheck port: POST {base-url}/budget/reservations, ONCE.
 * No retry loop: a POST that may have reached them is never sent twice.
 * Spring's exceptions stop here; the service only sees the two domain types.
 */
@Component
public class HttpBudgetCheck implements BudgetCheck {
    public static final String PATH = "/budget/reservations";

    private final RestClient client;

    public HttpBudgetCheck(RestClient downstreamRestClient) {
        this.client = downstreamRestClient;
    }

    @Override
    public void reserve(RequestId id, BusinessKey businessKey) {
        try {
            client.post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("requestId", id.value(), "businessKey", businessKey.value())) // ids only, no title
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw map(ex.getStatusCode().value());          // they answered 4xx or 5xx
        } catch (ResourceAccessException ex) {
            throw new DownstreamUnavailable("downstream timeout or connection refused"); // no status at all
        }
    }

    /** 429 and 5xx: try later. Any other 4xx: we sent something they refuse. */
    static RuntimeException map(int status) {
        if (status == 429 || status >= 500) {
            return new DownstreamUnavailable("downstream " + status);
        }
        return new DownstreamRejected("downstream " + status);
    }
}
