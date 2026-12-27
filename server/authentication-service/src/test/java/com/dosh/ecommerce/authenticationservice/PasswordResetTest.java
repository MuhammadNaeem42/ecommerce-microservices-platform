package com.dosh.ecommerce.authenticationservice;

import com.dosh.ecommerce.authenticationservice.client.NotificationClient;
import com.dosh.ecommerce.authenticationservice.dao.PasswordResetTokenRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import com.dosh.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetTest {

    private static final String GENERIC = "If an account uses that email, we've sent it a link to choose a new password.";

    @Autowired private MockMvc mvc;
    @Autowired private UserInfoRepository users;
    @Autowired private PasswordResetTokenRepository tokens;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private NotificationClient notifications;
    @MockitoBean private GoogleTokenVerifier googleTokenVerifier;

    @BeforeEach
    void setUp() throws Exception {
        tokens.deleteAll();
        users.deleteAll();
        when(notifications.sendPasswordReset(anyString(), anyString(), any(), anyString(), any())).thenReturn(true);
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"jane","email":"jane@example.com","password":"old password","firstName":"Jane","lastName":"Doe"}
                """)).andExpect(status().isCreated());
    }

    private ResultActions forgot(String email) throws Exception {
        return mvc.perform(post("/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions reset(String token, String password) throws Exception {
        return mvc.perform(post("/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions login(String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"jane\",\"password\":\"" + password + "\"}"));
    }

    /** The secret that was put in the email. */
    private String emailedToken() {
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(notifications, atLeastOnce()).sendPasswordReset(anyString(), eq("jane@example.com"), eq("Jane"),
                token.capture(), any());
        return token.getValue();
    }

    @Test
    void aResetLinkSetsANewPasswordOnceAndSignsIn() throws Exception {
        forgot("  Jane@Example.com ").andExpect(status().isAccepted()).andExpect(jsonPath("$.message").value(GENERIC));
        String token = emailedToken();
        assertThat(token).hasSizeGreaterThanOrEqualTo(43);
        // only a hash is stored
        assertThat(jdbc.queryForObject("select token_hash from password_reset_token", String.class))
                .hasSize(64).isNotEqualTo(token);

        reset(token, "short").andExpect(status().isBadRequest());
        reset(token, "brand new password")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.user.username").value("jane"));
        login("old password").andExpect(status().isUnauthorized());
        login("brand new password").andExpect(status().isOk());

        reset(token, "another password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("This link has expired or was already used. Ask for a new one."));
        reset("made-up-token", "another password").andExpect(status().isBadRequest());
    }

    @Test
    void unknownOrDisabledAccountsGetTheSameAnswerAndNoEmail() throws Exception {
        forgot("nobody@example.com").andExpect(status().isAccepted()).andExpect(jsonPath("$.message").value(GENERIC));
        UserInfo jane = users.findByUsername("jane").orElseThrow();
        jane.setDisabled(true);
        users.save(jane);
        forgot("jane@example.com").andExpect(status().isAccepted()).andExpect(jsonPath("$.message").value(GENERIC));
        verify(notifications, never()).sendPasswordReset(anyString(), anyString(), any(), anyString(), any());
        forgot("not an email").andExpect(status().isBadRequest());
    }

    @Test
    void oneLinkPerMinuteAndOlderLinksStopWorkingAfterAReset() throws Exception {
        forgot("jane@example.com");
        forgot("jane@example.com"); // within a minute: the first email stands
        verify(notifications, times(1)).sendPasswordReset(anyString(), anyString(), any(), anyString(), any());
        String first = emailedToken();

        // a minute later another link can be sent
        jdbc.update("update password_reset_token set created_at = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(120)));
        forgot("jane@example.com");
        String second = emailedToken();
        assertThat(second).isNotEqualTo(first);

        reset(second, "brand new password").andExpect(status().isOk());
        reset(first, "sneaky password").andExpect(status().isBadRequest());
    }

    @Test
    void expiredLinksAreRefused() throws Exception {
        forgot("jane@example.com");
        String token = emailedToken();
        jdbc.update("update password_reset_token set expires_at = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(1)));
        reset(token, "brand new password").andExpect(status().isBadRequest());
        login("old password").andExpect(status().isOk());
    }
}
