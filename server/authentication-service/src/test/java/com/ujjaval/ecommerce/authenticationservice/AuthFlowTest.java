package com.ujjaval.ecommerce.authenticationservice;

import com.jayway.jsonpath.JsonPath;
import com.ujjaval.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleProfile;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserInfoRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private GoogleTokenVerifier googleTokenVerifier;

    @BeforeEach
    void clean() {
        users.deleteAll();
        when(googleTokenVerifier.isConfigured()).thenReturn(true);
        when(googleTokenVerifier.clientId()).thenReturn("test-client-id.apps.googleusercontent.com");
    }

    private String signup(String username, String email) throws Exception {
        String body = mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"%s","email":"%s","password":"correct horse","firstName":"%s","lastName":"Tester"}
                        """.formatted(username, email, username)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void signupStoresBcryptHashAndReturnsToken() throws Exception {
        String token = signup("jane", "Jane@Example.com");
        UserInfo saved = users.findByUsername("jane").orElseThrow();
        assertThat(saved.getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getPassword()).startsWith("$2");
        assertThat(saved.getRole().name()).isEqualTo("USER");

        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("jane"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void signupRejectsDuplicatesAndInvalidInput() throws Exception {
        signup("jane", "jane@example.com");
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"jane","email":"other@example.com","password":"correct horse","firstName":"J","lastName":"D"}
                        """))
                .andExpect(status().isConflict());
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"x","email":"not-an-email","password":"short","firstName":"","lastName":"D"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.email").exists())
                .andExpect(jsonPath("$.details.password").exists());
    }

    @Test
    void loginByUsernameOrEmailAndRejectWrongPassword() throws Exception {
        signup("jane", "jane@example.com");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"jane\",\"password\":\"correct horse\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"JANE@example.com\",\"password\":\"correct horse\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"jane\",\"password\":\"wrong password\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"nobody\",\"password\":\"whatever1\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void legacyMd5PasswordIsAcceptedAndUpgradedToBcrypt() throws Exception {
        UserInfo legacy = new UserInfo();
        legacy.setUsername("old");
        legacy.setEmail("old@example.com");
        legacy.setFirstName("Old");
        legacy.setLastName("User");
        legacy.setPassword("5f4dcc3b5aa765d61d8327deb882cf99"); // md5("password")
        users.save(legacy);

        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"old\",\"password\":\"password\"}"))
                .andExpect(status().isOk());
        String upgraded = users.findByUsername("old").orElseThrow().getPassword();
        assertThat(upgraded).startsWith("$2");
        assertThat(passwordEncoder.matches("password", upgraded)).isTrue();
    }

    @Test
    void adminEmailIsPromotedAndCanManageUsers() throws Exception {
        String adminToken = signup("boss", "boss@example.com");
        String userToken = signup("jane", "jane@example.com");
        int janeId = users.findByUsername("jane").orElseThrow().getUserId();
        int bossId = users.findByUsername("boss").orElseThrow().getUserId();

        mvc.perform(get("/admin/users").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/users"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/admin/users").param("q", "jan").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].username").value("jane"));
        mvc.perform(get("/admin/users/stats").header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.admins").value(1));

        // disabling takes effect immediately: the old token stops working and sign-in is refused
        mvc.perform(patch("/admin/users/" + janeId).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disabled").value(true));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"jane\",\"password\":\"correct horse\"}"))
                .andExpect(status().isForbidden());

        // an admin cannot lock themselves out
        mvc.perform(patch("/admin/users/" + bossId).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/admin/users/" + bossId).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":true}"))
                .andExpect(status().isBadRequest());

        // promote jane; her new sign-in carries the ADMIN role
        mvc.perform(patch("/admin/users/" + janeId).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":false,\"role\":\"ADMIN\"}"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"jane\",\"password\":\"correct horse\"}"))
                .andExpect(jsonPath("$.user.role").value("ADMIN"));
    }

    @Test
    void googleSignInCreatesAccountThenLinksByEmail() throws Exception {
        when(googleTokenVerifier.verify("good-token"))
                .thenReturn(Optional.of(new GoogleProfile("sub-1", "Ann.Lee@Gmail.com", "Ann", "Lee")));
        when(googleTokenVerifier.verify("bad-token")).thenReturn(Optional.empty());

        mvc.perform(post("/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"good-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("ann.lee@gmail.com"))
                .andExpect(jsonPath("$.user.username").value("ann.lee"))
                .andExpect(jsonPath("$.user.googleAccount").value(true));
        mvc.perform(post("/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"good-token\"}"))
                .andExpect(status().isOk());
        assertThat(users.count()).isEqualTo(1);

        mvc.perform(post("/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"bad-token\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void googleSignInIsRefusedWhenNotConfigured() throws Exception {
        when(googleTokenVerifier.isConfigured()).thenReturn(false);
        when(googleTokenVerifier.verify(anyString())).thenReturn(Optional.empty());
        mvc.perform(post("/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"x\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void publicConfigExposesGoogleClientIdOnly() throws Exception {
        mvc.perform(get("/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.googleClientId").value(startsWith("test-client-id")));
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        mvc.perform(get("/auth/me").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }
}
