package com.ujjaval.ecommerce.authenticationservice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ujjaval.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleProfile;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import com.ujjaval.ecommerce.authenticationservice.util.JwtUtil;
import com.ujjaval.ecommerce.authenticationservice.util.Md5Util;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserInfoRepository repository;

    @Autowired
    private JwtUtil jwtUtil;

    @MockBean
    private GoogleTokenVerifier googleTokenVerifier;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        when(googleTokenVerifier.isConfigured()).thenReturn(true);
    }

    @Test
    void signupStoresBcryptHashAndSignInReturnsJwt() throws Exception {
        signup("jane", "s3cret:pass", "Jane@Example.com")
                .andExpect(jsonPath("$.account_creation_status").value("success"));

        String stored = repository.findByUsername("jane").orElseThrow().getPassword();
        assertThat(stored).startsWith("$2a$").doesNotContain("s3cret");
        assertThat(repository.findByUsername("jane").orElseThrow().getEmail()).isEqualTo("jane@example.com");

        // the password contains ':' which the old split(":") broke
        String body = mvc.perform(post("/authenticate").header("Authorization", basic("jane", "s3cret:pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Jane"))
                .andReturn().getResponse().getContentAsString();
        String jwt = objectMapper.readTree(body).get("jwt").asText();
        assertThat(jwtUtil.extractUsername(jwt)).isEqualTo("jane");
    }

    @Test
    void wrongPasswordAndUnknownUserAreRejected() throws Exception {
        signup("jane", "correct-horse", "jane@example.com");
        mvc.perform(post("/authenticate").header("Authorization", basic("jane", "wrong-pass")))
                .andExpect(jsonPath("$.jwt").doesNotExist())
                .andExpect(jsonPath("$.error").value("Incorrect username or password."));
        mvc.perform(post("/authenticate").header("Authorization", basic("nobody", "whatever1")))
                .andExpect(jsonPath("$.error").value("Username does not exist."));
        mvc.perform(post("/authenticate"))
                .andExpect(jsonPath("$.error").value("Username and password are required."));
    }

    @Test
    void signupValidatesInputAndDuplicates() throws Exception {
        signup("jane", "short", "jane@example.com")
                .andExpect(jsonPath("$.error_msg").value("Password must be 8 characters or more"));
        signup("jane", "long-enough", "not-an-email")
                .andExpect(jsonPath("$.error_msg").value("Invalid email address"));
        signup("jane", "long-enough", "jane@example.com")
                .andExpect(jsonPath("$.account_creation_status").value("success"));
        signup("jane", "long-enough", "other@example.com")
                .andExpect(jsonPath("$.error_msg").value("Username already exist"));
        signup("janet", "long-enough", "JANE@example.com")
                .andExpect(jsonPath("$.error_msg").value("Email already exist"));
    }

    @Test
    void legacyMd5PasswordStillWorksAndIsUpgradedToBcrypt() throws Exception {
        repository.createUserProfile("old", "Old", "User", "old@example.com",
                Md5Util.getInstance().getMd5Hash("legacy-pass"));

        mvc.perform(post("/authenticate").header("Authorization", basic("old", "legacy-pass")))
                .andExpect(jsonPath("$.jwt").isNotEmpty());

        assertThat(repository.findByUsername("old").orElseThrow().getPassword()).startsWith("$2a$");

        mvc.perform(post("/authenticate").header("Authorization", basic("old", "legacy-pass")))
                .andExpect(jsonPath("$.jwt").isNotEmpty());
    }

    @Test
    void googleSignInCreatesAccountThenReusesIt() throws Exception {
        when(googleTokenVerifier.verify("good-token")).thenReturn(Optional.of(
                new GoogleProfile("123", "Sam@Gmail.com", "Sam", "Lee")));

        JsonNode first = googleSignIn("good-token", 200);
        assertThat(first.get("firstName").asText()).isEqualTo("Sam");
        assertThat(jwtUtil.extractUsername(first.get("jwt").asText())).isEqualTo("sam@gmail.com");
        assertThat(repository.count()).isEqualTo(1);

        googleSignIn("good-token", 200);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void googleSignInLinksExistingAccountByEmail() throws Exception {
        signup("jane", "long-enough", "jane@example.com");
        when(googleTokenVerifier.verify("jane-token")).thenReturn(Optional.of(
                new GoogleProfile("9", "jane@example.com", "Jane", "Doe")));

        JsonNode body = googleSignIn("jane-token", 200);
        assertThat(jwtUtil.extractUsername(body.get("jwt").asText())).isEqualTo("jane");
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void invalidGoogleTokenIsRejected() throws Exception {
        when(googleTokenVerifier.verify(anyString())).thenReturn(Optional.empty());
        JsonNode body = googleSignIn("forged", 401);
        assertThat(body.get("jwt").isNull()).isTrue();
        assertThat(repository.count()).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions signup(String username, String password, String email) throws Exception {
        String json = String.format("{\"username\":\"%s\",\"password\":\"%s\",\"firstname\":\"Jane\",\"lastname\":\"Doe\",\"email\":\"%s\"}",
                username, password, email);
        return mvc.perform(post("/signup").contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk());
    }

    private JsonNode googleSignIn(String credential, int expectedStatus) throws Exception {
        String body = mvc.perform(post("/signin-using-google-auth").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"credential\":\"" + credential + "\"}"))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private static String basic(String user, String pass) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8));
    }
}
