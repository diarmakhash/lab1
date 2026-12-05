package org.narxoz.client;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Builds the one RestClient that talks to the budget service.
 * The @Bean gets Boot's RestClient.Builder, so every call is timed by Micrometer (in-process metrics).
 * The socket tests call downstream(RestClient.builder(), ...) directly, without Spring.
 */
@Configuration
public class DownstreamClient {
    public static final String CORRELATION_HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    @Bean
    RestClient downstreamRestClient(RestClient.Builder builder, DownstreamProperties props) {
        return downstream(builder, props);
    }

    public static RestClient downstream(RestClient.Builder builder, DownstreamProperties props) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        return builder
                .baseUrl(props.baseUrl().toString())
                .requestFactory(factory)
                .requestInterceptor((req, body, exec) -> {
                    String id = MDC.get(MDC_KEY);
                    if (id != null) {
                        req.getHeaders().set(CORRELATION_HEADER, id); // the same id leaves with the POST
                    }
                    return exec.execute(req, body);
                })
                .build();
    }
}
