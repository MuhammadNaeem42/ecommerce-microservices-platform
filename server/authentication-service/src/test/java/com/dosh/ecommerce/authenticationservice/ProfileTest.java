package com.dosh.ecommerce.authenticationservice;

import com.dosh.ecommerce.authenticationservice.client.NotificationClient;
import com.dosh.ecommerce.authenticationservice.dao.PasswordResetTokenRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserAddressRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import com.dosh.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProfileTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserInfoRepository users;
    @Autowired private UserAddressRepository addresses;
    @Autowired private PasswordResetTokenRepository tokens;
    @MockitoBean private NotificationClient notifications;
    @MockitoBean private GoogleTokenVerifier googleTokenVerifier;

    private String jane;
    private String bob;

    @BeforeEach
    void setUp() throws Exception {
        addresses.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
        when(notifications.sendPasswordReset(anyString(), anyString(), any(), anyString(), any())).thenReturn(true);
        jane = signup("jane", "Jane");
        bob = signup("bob", "Bob");
    }

    private String signup(String username, String firstName) throws Exception {
        String body = mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"%s","email":"%s@example.com","password":"old password","firstName":"%s","lastName":"Doe"}
                        """.formatted(username, username, firstName)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String json) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (json != null) request.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(request);
    }

    private static String address(String label, String line1, boolean isDefault) {
        return """
                {"label":"%s","firstName":"Jane","lastName":"Doe","phoneNumber":"512-555-0100","addressLine1":"%s",
                 "addressLine2":"  ","city":"Austin","stateCode":"tx","zipCode":"73301","isDefault":%s}
                """.formatted(label, line1, isDefault);
    }

    private long addAddress(String token, String json) throws Exception {
        String body = call(post("/auth/me/addresses"), token, json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void customersChangeTheirNameAndGetATokenWithIt() throws Exception {
        call(patch("/auth/me"), jane, "{\"firstName\":\" \",\"lastName\":\"Doe\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.firstName").value("First name is required"));

        String body = call(patch("/auth/me"), jane, "{\"firstName\":\" Janet \",\"lastName\":\"Smith\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.firstName").value("Janet"))
                .andExpect(jsonPath("$.user.lastName").value("Smith"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        org.assertj.core.api.Assertions.assertThat(payload).contains("\"name\":\"Janet S.\"");
        call(get("/auth/me"), token, null).andExpect(jsonPath("$.firstName").value("Janet"));
        call(patch("/auth/me"), null, "{\"firstName\":\"X\",\"lastName\":\"Y\"}")
                .andExpect(r -> org.assertj.core.api.Assertions.assertThat(r.getResponse().getStatus()).isIn(401, 403));
    }

    @Test
    void changingThePasswordNeedsTheCurrentOneAndVoidsResetLinks() throws Exception {
        call(post("/auth/password/forgot"), null, "{\"email\":\"jane@example.com\"}").andExpect(status().isAccepted());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(notifications).sendPasswordReset(anyString(), eq("jane@example.com"), any(), link.capture(), any());

        call(post("/auth/me/password"), jane, "{\"currentPassword\":\"wrong one\",\"newPassword\":\"new password\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.currentPassword").value("That isn't your current password."));
        call(post("/auth/me/password"), jane, "{\"currentPassword\":\"old password\",\"newPassword\":\"old password\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").exists());
        call(post("/auth/me/password"), jane, "{\"currentPassword\":\"old password\",\"newPassword\":\"short\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").value("Password must be 8 to 128 characters"));

        call(post("/auth/me/password"), jane, "{\"currentPassword\":\"old password\",\"newPassword\":\"new password\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.passwordChangedAt").isNotEmpty());
        call(post("/auth/login"), null, "{\"login\":\"jane\",\"password\":\"old password\"}").andExpect(status().isUnauthorized());
        call(post("/auth/login"), null, "{\"login\":\"jane\",\"password\":\"new password\"}").andExpect(status().isOk());
        // the link asked for before the change no longer works
        call(post("/auth/password/reset"), null, "{\"token\":\"" + link.getValue() + "\",\"password\":\"third password\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void googleAccountsWithoutAPasswordAreToldToUseTheEmailedLink() throws Exception {
        UserInfo user = users.findByUsername("bob").orElseThrow();
        user.setGoogleAccount(true);
        user.setPasswordChangedAt(null);
        users.save(user);

        call(get("/auth/me"), bob, null).andExpect(jsonPath("$.hasPassword").value(false));
        call(post("/auth/me/password"), bob, "{\"currentPassword\":\"anything\",\"newPassword\":\"new password\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Google")));
        call(get("/auth/me"), jane, null).andExpect(jsonPath("$.hasPassword").value(true));
    }

    @Test
    void customersKeepAnAddressBookWithOneDefault() throws Exception {
        long home = addAddress(jane, address("Home", "1 Main St", false));
        long work = addAddress(jane, address("Work", "2 Office Rd", false));
        call(get("/auth/me/addresses"), jane, null)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(home))          // the first one became the default
                .andExpect(jsonPath("$[0].isDefault").value(true))
                .andExpect(jsonPath("$[0].stateCode").value("TX"))
                .andExpect(jsonPath("$[0].addressLine2").doesNotExist())
                .andExpect(jsonPath("$[1].isDefault").value(false));

        call(put("/auth/me/addresses/" + work), jane, address("Office", "2 Office Rd", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.label").value("Office"));
        call(get("/auth/me/addresses"), jane, null)
                .andExpect(jsonPath("$[0].id").value(work))
                .andExpect(jsonPath("$[0].isDefault").value(true))
                .andExpect(jsonPath("$[1].isDefault").value(false));

        // someone else's address cannot be seen, changed or deleted
        call(get("/auth/me/addresses"), bob, null).andExpect(jsonPath("$.length()").value(0));
        call(put("/auth/me/addresses/" + work), bob, address("Mine", "3 Other St", true)).andExpect(status().isNotFound());
        call(delete("/auth/me/addresses/" + work), bob, null).andExpect(status().isNotFound());

        // deleting the default hands it to another address
        call(delete("/auth/me/addresses/" + work), jane, null).andExpect(status().isNoContent());
        call(get("/auth/me/addresses"), jane, null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(home))
                .andExpect(jsonPath("$[0].isDefault").value(true));
    }

    @Test
    void addressesFollowTheCheckoutRulesAndAreLimited() throws Exception {
        call(post("/auth/me/addresses"), jane, address("Home", "1 Main St", false).replace("73301", "7330"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.zipCode").value("Enter a valid ZIP code"));
        call(post("/auth/me/addresses"), jane, address("Home", "1 Main St", false).replace("512-555-0100", "555"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.phoneNumber").exists());
        for (int i = 0; i < 10; i++) {
            addAddress(jane, address("A" + i, i + " Main St", false));
        }
        call(post("/auth/me/addresses"), jane, address("One more", "11 Main St", false))
                .andExpect(status().isConflict());
    }
}
