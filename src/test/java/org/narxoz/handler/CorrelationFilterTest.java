package org.narxoz.handler;

import org.junit.jupiter.api.Test;
import org.narxoz.config.Application;
import org.narxoz.config.RequestService;
import org.narxoz.domain.DownstreamRejected;
import org.narxoz.domain.DownstreamUnavailable;
import org.narxoz.domain.RequestId;
import org.narxoz.security.SecurityConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lab 6: one correlation id, chosen by CorrelationFilter before Spring Security.
 * The same value is in the response header and the error body, also on 401 and 403.
 * Required budget call: unavailable is 503 DOWNSTREAM, rejected is 422 DOWNSTREAM_REJECTED.
 */
@WebMvcTest(RequestController.class)
@ContextConfiguration(classes = Application.class)
@Import({CorrelationFilter.class, SecurityConfig.class, SecurityErrorHandlers.class})
class CorrelationFilterTest {
    private static final String URL = "/api/v1/purchase-requests";
    private static final RequestId ID = RequestId.newId();
    private static final String APPROVE = URL + "/" + ID.value() + "/approve";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RequestService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor as(String username, String role) {
        return jwt().jwt(token -> token.subject(username))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** The body id must equal the response header id. */
    private static void sameIdInHeaderAndBody(MvcResult result) throws Exception {
        String header = result.getResponse().getHeader("X-Correlation-Id");
        String body = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId");
        assertEquals(header, body);
    }

    @Test
    void callerIdComesBackInTheHeader() throws Exception {
        mvc.perform(get(URL + "/" + ID.value()).header("X-Correlation-Id", "pr-4421"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-Id", "pr-4421"))
                .andExpect(jsonPath("$.correlationId").value("pr-4421"));
    }

    @Test
    void noHeaderMeansOneGeneratedUuidInHeaderAndBody() throws Exception {
        MvcResult result = mvc.perform(get(URL + "/" + ID.value()))
                .andExpect(status().isUnauthorized())
                .andReturn();

        String id = result.getResponse().getHeader("X-Correlation-Id");
        UUID.fromString(id); // a UUID, not "missing"
        sameIdInHeaderAndBody(result);
    }

    @Test
    void headerOf65CharactersIsReplaced() throws Exception {
        String tooLong = "a".repeat(65);
        MvcResult result = mvc.perform(get(URL + "/" + ID.value()).header("X-Correlation-Id", tooLong))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-Id", not(tooLong)))
                .andReturn();

        sameIdInHeaderAndBody(result);
    }

    @Test
    void headerWithASpaceIsReplaced() throws Exception {
        MvcResult result = mvc.perform(get(URL + "/" + ID.value()).header("X-Correlation-Id", "pr 4421"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertNotEquals("pr 4421", result.getResponse().getHeader("X-Correlation-Id"));
        sameIdInHeaderAndBody(result);
    }

    @Test
    void the403BodyUsesTheSameId() throws Exception {
        mvc.perform(post(APPROVE).with(as("aigerim", SecurityConfig.REQUESTER)).header("X-Correlation-Id", "pr-403"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("X-Correlation-Id", "pr-403"))
                .andExpect(jsonPath("$.correlationId").value("pr-403"));
    }

    @Test
    void the403WithoutHeaderDoesNotMintASecondId() throws Exception {
        MvcResult result = mvc.perform(post(APPROVE).with(as("aigerim", SecurityConfig.REQUESTER)))
                .andExpect(status().isForbidden())
                .andReturn();

        sameIdInHeaderAndBody(result);
    }

    @Test
    void the400BodyUsesTheSameId() throws Exception {
        mvc.perform(get(URL + "/PR-19").with(as("aigerim", SecurityConfig.REQUESTER)).header("X-Correlation-Id", "pr-400"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Correlation-Id", "pr-400"))
                .andExpect(jsonPath("$.correlationId").value("pr-400"));
    }

    @Test
    void budgetUnavailableIs503Downstream() throws Exception {
        when(service.approve(any(), any())).thenThrow(new DownstreamUnavailable("downstream timeout or connection refused"));

        mvc.perform(post(APPROVE).with(as("daniyar", SecurityConfig.APPROVER)).header("X-Correlation-Id", "pr-4421"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"))
                .andExpect(jsonPath("$.correlationId").value("pr-4421"))
                .andExpect(header().string("X-Correlation-Id", "pr-4421"));

        verify(service).approve(ID, "daniyar");
    }

    @Test
    void budgetRejectedIs422DownstreamRejected() throws Exception {
        when(service.approve(any(), any())).thenThrow(new DownstreamRejected("downstream 400"));

        mvc.perform(post(APPROVE).with(as("daniyar", SecurityConfig.APPROVER)).header("X-Correlation-Id", "pr-422"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("downstream rejected the request"))
                .andExpect(jsonPath("$.correlationId").value("pr-422"));
    }
}
