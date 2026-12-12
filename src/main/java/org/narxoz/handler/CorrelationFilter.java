package org.narxoz.handler;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.narxoz.client.DownstreamClient;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Lab 6: the ONE place that chooses the correlation id, before Spring Security runs.
 * The id goes to the response header and to MDC. The advice, the 401/403 handlers,
 * the outbound POST and the log pattern all read it from MDC. Nobody else mints an id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {
    public static final String HEADER = DownstreamClient.CORRELATION_HEADER;
    public static final String MDC_KEY = DownstreamClient.MDC_KEY;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String id = clean(req.getHeader(HEADER));
        res.setHeader(HEADER, id);
        MDC.put(MDC_KEY, id);
        try {
            chain.doFilter(req, res);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** Keep a sane caller id; replace blank, longer than 64, or containing whitespace. */
    static String clean(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 64) {
            return UUID.randomUUID().toString();
        }
        if (raw.chars().anyMatch(Character::isWhitespace)) {
            return UUID.randomUUID().toString();
        }
        return raw;
    }

    /** The one reader. "missing" means the filter did not run for this request. */
    public static String correlation() {
        String id = MDC.get(MDC_KEY);
        return id == null || id.isBlank() ? "missing" : id;
    }
}
