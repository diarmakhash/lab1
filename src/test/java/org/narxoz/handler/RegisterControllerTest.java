package org.narxoz.handler;

import org.junit.jupiter.api.Test;
import org.narxoz.config.AccountService;
import org.narxoz.config.Application;
import org.narxoz.domain.UsernameTaken;
import org.narxoz.security.SecurityConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/v1/auth/register through the real filter chain, no token, mocked service, no database.
 */
@WebMvcTest(RegisterController.class)
@ContextConfiguration(classes = Application.class)
@Import({SecurityConfig.class, SecurityErrorHandlers.class})
class RegisterControllerTest {
    private static final String REGISTER = "/api/v1/auth/register";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AccountService accounts;

    private static String body(String username, String password) {
        return """
                {"username": "%s", "password": "%s"}
                """.formatted(username, password);
    }

    @Test
    void goodBodyIs201WithNameAndRequesterRoleAndNoPassword() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("madina", "long-enough-pw")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("madina"))
                .andExpect(jsonPath("$.role").value("REQUESTER"))
                .andExpect(content().string(not(containsString("long-enough-pw"))));
        verify(accounts).register("madina", "long-enough-pw");
    }

    @Test
    void shortPasswordIs400AndNothingIsStored() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("madina", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("password")));
        verifyNoInteractions(accounts);
    }

    @Test
    void badUsernameIs400() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("Bad Name!", "long-enough-pw")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("username")));
        verifyNoInteractions(accounts);
    }

    @Test
    void takenUsernameIs409() throws Exception {
        doThrow(new UsernameTaken("madina")).when(accounts).register("madina", "long-enough-pw");
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("madina", "long-enough-pw")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
                .andExpect(jsonPath("$.message").value("username already taken"));
    }

    @Test
    void thereIsNoRoleFieldToAskForApprover() throws Exception {
        // an extra "role" field is ignored: the response still says REQUESTER
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"sneaky\",\"password\":\"long-enough-pw\",\"role\":\"APPROVER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("REQUESTER"));
    }
}
