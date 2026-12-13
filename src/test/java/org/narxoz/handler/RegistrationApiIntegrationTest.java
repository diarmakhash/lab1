package org.narxoz.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.narxoz.config.Application;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole app on the dev profile against real PostgreSQL: register, then log in with the new account.
 * NO @Transactional here: counts must see committed rows.
 */
@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class RegistrationApiIntegrationTest {
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    @BeforeEach
    void empty() {
        jdbc.update("DELETE FROM app_user"); // rows only, the table stays
    }

    private static String creds(String username, String password) {
        return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password);
    }

    private void register(String username, String password) throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(creds(username, password)))
                .andExpect(status().isCreated());
    }

    @Test
    void registeredAccountCanLogInAndIsARequester() throws Exception {
        register("madina", "long-enough-pw");

        String response = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                        .content(creds("madina", "long-enough-pw")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + json.readTree(response).get("accessToken").asText();

        mvc.perform(get("/api/me").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("madina"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_REQUESTER"));

        // the locked action is still for APPROVER only: 403 before the service is reached
        mvc.perform(post("/api/v1/purchase-requests/" + UUID.randomUUID() + "/approve").header("Authorization", bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void wrongPasswordForARegisteredAccountIs401() throws Exception {
        register("madina", "long-enough-pw");

        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(creds("madina", "not-the-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("bad username or password"));
    }

    @Test
    void secondRegisterOfTheSameNameIs409AndCountStays1() throws Exception {
        register("madina", "long-enough-pw");

        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(creds("madina", "other-password-1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM app_user WHERE username = 'madina'", Integer.class));
    }

    @Test
    void thePasswordIsStoredOnlyAsABcryptHash() throws Exception {
        register("madina", "long-enough-pw");

        String stored = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = 'madina'", String.class);
        assertNotEquals("long-enough-pw", stored);
        assertTrue(stored.startsWith("{bcrypt}"), stored);
    }
}
