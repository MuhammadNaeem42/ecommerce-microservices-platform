package com.dosh.ecommerce.selleraccountservice;

import com.dosh.ecommerce.selleraccountservice.client.CatalogClient;
import com.dosh.ecommerce.selleraccountservice.client.CatalogClient.SellerUpdate;
import com.dosh.ecommerce.selleraccountservice.client.NotificationClient;
import com.dosh.ecommerce.selleraccountservice.client.NotificationClient.SellerEmail;
import com.dosh.ecommerce.selleraccountservice.repository.ShopDocumentRepository;
import com.dosh.ecommerce.selleraccountservice.repository.ShopRepository;
import com.dosh.ecommerce.selleraccountservice.service.ShopService;
import com.dosh.ecommerce.selleraccountservice.service.ShopOutbox;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest
@AutoConfigureMockMvc
class ShopApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired private MockMvc mvc;
    @Autowired private ShopRepository shops;
    @Autowired private ShopDocumentRepository documents;
    @Autowired private ShopService shopService;
    @Autowired private ShopOutbox outbox;
    @MockitoBean private CatalogClient catalog;
    @MockitoBean private NotificationClient notifications;

    private final String admin = token("boss", "ADMIN", 1L);

    @BeforeEach
    void clean() {
        documents.deleteAll();
        shops.deleteAll();
        when(catalog.updateSeller(any(), any())).thenReturn(true);
        when(notifications.sellerEmail(any())).thenReturn(true);
    }

    private static String token(String user, String role, Long uid) {
        return Jwts.builder().subject(user).claim("roles", List.of(role)).claim("uid", uid).claim("name", "Test U.")
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private ResultActions apply(String token, String name) throws Exception {
        return as(token, post("/sellers/me").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"%s","description":"  Small-batch coffee gear.  ","contactEmail":" Shop@Example.test "}""".formatted(name)));
    }

    private ResultActions decide(Long id, String action, String reason) throws Exception {
        return as(admin, post("/admin/sellers/" + id + "/" + action).contentType(MediaType.APPLICATION_JSON)
                .content(reason == null ? "{}" : "{\"reason\":\"" + reason + "\"}"));
    }

    private List<SellerEmail> emails() {
        ArgumentCaptor<SellerEmail> sent = ArgumentCaptor.forClass(SellerEmail.class);
        verify(notifications, atLeast(0)).sellerEmail(sent.capture());
        return sent.getAllValues();
    }

    private static long id(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions upload(String token, String name, byte[] bytes, String kind) throws Exception {
        return as(token, multipart("/sellers/me/documents").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                .param("kind", kind));
    }

    private static final byte[] PDF = "%PDF-1.4\n% an identity card\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13};

    @Test
    void shopsHaveAPageGoOnHolidayAndGetVerified() throws Exception {
        String jane = token("jane", "USER", 7L);
        String bob = token("bob", "USER", 8L);
        long janes = id(apply(jane, "Noir Coffee"));
        apply(bob, "Bob's Boots");
        decide(janes, "approve", null).andExpect(status().isOk());

        // the shop's page: logo, banner, policies
        as(jane, put("/sellers/me/profile").contentType(MediaType.APPLICATION_JSON).content("""
                {"logoUrl":"javascript:alert(1)"}""")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.logoUrl").value("Upload an image"));
        as(jane, put("/sellers/me/profile").contentType(MediaType.APPLICATION_JSON).content("""
                {"logoUrl":"/images/logo.png","bannerUrl":"https://cdn.example.com/b.jpg",
                 "shippingPolicy":" Sent within 2 days. ","returnPolicy":"  "}""")).andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingPolicy").value("Sent within 2 days."))
                .andExpect(jsonPath("$.returnPolicy").doesNotExist());
        mvc.perform(get("/shops/noir-coffee"))
                .andExpect(jsonPath("$.logoUrl").value("/images/logo.png"))
                .andExpect(jsonPath("$.bannerUrl").value("https://cdn.example.com/b.jpg"))
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.onHoliday").value(false));

        // a holiday: products hidden (the catalog hears) until the day the shop is back
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        as(jane, put("/sellers/me/holiday").contentType(MediaType.APPLICATION_JSON).content("{\"backOn\":\"" + today + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.backOn").exists());
        as(bob, put("/sellers/me/holiday").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict()); // not open yet
        as(jane, put("/sellers/me/holiday").contentType(MediaType.APPLICATION_JSON)
                .content("{\"backOn\":\"" + today.plusDays(3) + "\",\"message\":\" Back after the holidays \"}"))
                .andExpect(jsonPath("$.onHoliday").value(true))
                .andExpect(jsonPath("$.holidayMessage").value("Back after the holidays"));
        outbox.send();
        verify(catalog).updateSeller(janes, new SellerUpdate("jane", "Noir Coffee", "noir-coffee", true, true, false));
        mvc.perform(get("/shops/noir-coffee"))
                .andExpect(jsonPath("$.onHoliday").value(true))
                .andExpect(jsonPath("$.holidayBackOn").value(today.plusDays(3).toString()));
        // the day comes: open again by itself
        var shop = shops.findById(janes).orElseThrow();
        shop.startHoliday(today, "Back today");
        shops.save(shop);
        assertThat(shopService.endFinishedHolidays()).isEqualTo(1);
        outbox.send();
        verify(catalog).updateSeller(janes, new SellerUpdate("jane", "Noir Coffee", "noir-coffee", true, false, false));
        as(jane, put("/sellers/me/holiday").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(jsonPath("$.onHoliday").value(true));
        as(jane, delete("/sellers/me/holiday")).andExpect(jsonPath("$.onHoliday").value(false));

        // verification documents: private, checked by the store
        upload(jane, "notes.txt", "hello".getBytes(StandardCharsets.UTF_8), "OTHER").andExpect(status().isUnsupportedMediaType());
        upload(jane, "big.pdf", java.util.Arrays.copyOf(PDF, 10 * 1024 * 1024 + 1), "OTHER").andExpect(status().isPayloadTooLarge());
        long registration = id(upload(jane, "C:\\docs\\registration.pdf", PDF, "BUSINESS_REGISTRATION").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("registration.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf")));
        as(jane, post("/sellers/me/verification")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Add an identity document (ID card or passport) first."));
        long identity = id(upload(jane, "id card.png", PNG, "IDENTITY").andExpect(jsonPath("$.contentType").value("image/png")));
        as(jane, post("/sellers/me/verification")).andExpect(jsonPath("$.verification.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.verification.documents.length()").value(2));
        upload(jane, "more.pdf", PDF, "OTHER").andExpect(status().isConflict());
        as(jane, delete("/sellers/me/documents/" + registration)).andExpect(status().isConflict());
        outbox.send();
        assertThat(emails()).anySatisfy(e -> {
            assertThat(e.event()).isEqualTo("VERIFICATION_SUBMITTED");
            assertThat(e.to()).isEqualTo("boss@example.test");
            assertThat(e.key()).startsWith("shop-" + janes + "-docs-1-");
        });

        // only the owner and the admins can open a document
        as(jane, get("/sellers/me/documents/" + identity + "/file")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PNG));
        as(bob, get("/sellers/me/documents/" + identity + "/file")).andExpect(status().isNotFound());
        as(null, get("/sellers/me/documents/" + identity + "/file")).andExpect(status().isUnauthorized());
        as(admin, get("/admin/sellers/" + janes + "/documents/" + identity + "/file")).andExpect(content().bytes(PNG));
        as(bob, get("/admin/sellers/" + janes + "/documents/" + identity + "/file")).andExpect(status().isForbidden());

        // refused with a reason, fixed, sent again, verified
        decide(janes, "verification/reject", null).andExpect(status().isBadRequest());
        decide(janes, "verification/reject", "The registration is for another business")
                .andExpect(jsonPath("$.verification.status").value("REJECTED"))
                .andExpect(jsonPath("$.verification.note").value("The registration is for another business"));
        outbox.send();
        assertThat(emails()).anySatisfy(e -> {
            assertThat(e.event()).isEqualTo("VERIFICATION_REJECTED");
            assertThat(e.note()).isEqualTo("The registration is for another business");
        });
        as(jane, delete("/sellers/me/documents/" + registration)).andExpect(status().isNoContent());
        as(jane, post("/sellers/me/verification")).andExpect(jsonPath("$.verification.status").value("SUBMITTED"));
        decide(janes, "verify", null).andExpect(jsonPath("$.verification.status").value("VERIFIED"))
                .andExpect(jsonPath("$.verificationDecidedBy").value("boss"));
        decide(janes, "verify", null).andExpect(status().isConflict());
        outbox.send();
        assertThat(emails()).anySatisfy(e -> assertThat(e.event()).isEqualTo("VERIFIED"));
        verify(catalog).updateSeller(janes, new SellerUpdate("jane", "Noir Coffee", "noir-coffee", true, false, true));
        mvc.perform(get("/shops/noir-coffee")).andExpect(jsonPath("$.verified").value(true));
        mvc.perform(get("/internal/sellers/" + janes).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.verified").value(true));
        upload(jane, "late.pdf", PDF, "OTHER").andExpect(status().isConflict());
        as(admin, get("/admin/sellers").param("q", "noir")).andExpect(jsonPath("$.items[0].verification").value("VERIFIED"));
    }

    @Test
    void sellersApplyAndTheStoreDecides() throws Exception {
        String jane = token("jane", "USER", 7L);
        String bob = token("bob", "USER", 8L);
        String carl = token("carl", "USER", 9L);
        apply(null, "Café Noir & Co.").andExpect(status().isUnauthorized());
        as(jane, get("/sellers/me")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("You haven't applied to sell yet."));

        long janes = id(apply(jane, "  Café   Noir & Co. ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Café Noir & Co."))
                .andExpect(jsonPath("$.slug").value("cafe-noir-co"))
                .andExpect(jsonPath("$.description").value("Small-batch coffee gear."))
                .andExpect(jsonPath("$.contactEmail").value("Shop@Example.test"))
                .andExpect(jsonPath("$.status").value("PENDING")));
        assertThat(shops.findById(janes).orElseThrow().getOwnerUserId()).isEqualTo(7L);
        apply(jane, "Another Shop").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Your application is already waiting for the store."));
        apply(bob, "CAFÉ NOIR & CO.").andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.name").value("Another shop already has this name."));
        apply(bob, "<script>").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.name").value("Use letters, numbers, spaces and & ' . , - only"));
        long bobs = id(apply(bob, "Bob's Boots").andExpect(status().isCreated()).andExpect(jsonPath("$.slug").value("bob-s-boots")));
        long carls = id(apply(carl, "Cafe Noir Co").andExpect(status().isCreated()).andExpect(jsonPath("$.slug").value("cafe-noir-co-2")));
        mvc.perform(get("/shops/cafe-noir-co")).andExpect(status().isNotFound()); // not open yet

        as(jane, get("/admin/sellers")).andExpect(status().isForbidden());
        as(admin, get("/admin/sellers").param("status", "PENDING"))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Café Noir & Co.")); // oldest first
        as(admin, get("/admin/sellers/counts")).andExpect(jsonPath("$.pending").value(3));
        as(admin, get("/admin/sellers").param("q", "BOOTS")).andExpect(jsonPath("$.total").value(1));

        // the catalog hears of each shop (closed for now); the admins of each application, once
        outbox.send();
        verify(catalog).updateSeller(janes, new SellerUpdate("jane", "Café Noir & Co.", "cafe-noir-co", false, false, false));
        assertThat(emails()).extracting(SellerEmail::event, SellerEmail::to)
                .containsOnly(org.assertj.core.groups.Tuple.tuple("APPLIED", "boss@example.test")).hasSize(3);
        outbox.send();
        verify(catalog, times(3)).updateSeller(any(), any());
        assertThat(emails()).hasSize(3);

        // approved: open in the catalog, and the seller is told (notification-service down at first: retried, same key)
        when(notifications.sellerEmail(any())).thenReturn(false, true);
        decide(janes, "approve", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value("boss"));
        decide(janes, "approve", null).andExpect(status().isConflict());
        outbox.send();
        outbox.send();
        verify(catalog).updateSeller(janes, new SellerUpdate("jane", "Café Noir & Co.", "cafe-noir-co", true, false, false));
        List<SellerEmail> approved = emails().stream().filter(e -> e.event().equals("APPROVED")).toList();
        assertThat(approved).hasSize(2);
        assertThat(approved.get(0).key()).isEqualTo(approved.get(1).key());
        assertThat(approved.get(1).to()).isEqualTo("Shop@Example.test");
        assertThat(approved.get(1).shopSlug()).isEqualTo("cafe-noir-co");
        mvc.perform(get("/shops/cafe-noir-co")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Café Noir & Co."))
                .andExpect(jsonPath("$.contactEmail").doesNotExist());

        // rejected with a reason; the seller fixes it and sends it again, which tells the admins again
        decide(bobs, "reject", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.reason").value("Tell the seller why, so they can fix it."));
        decide(bobs, "reject", "Add what you sell").andExpect(jsonPath("$.status").value("REJECTED"));
        as(bob, get("/sellers/me")).andExpect(jsonPath("$.statusNote").value("Add what you sell"));
        as(bob, put("/sellers/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Bob's Boots\",\"contactEmail\":\"bob@example.test\"}"))
                .andExpect(status().isConflict());
        apply(bob, "Bob's Boots").andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.statusNote").doesNotExist()).andExpect(jsonPath("$.slug").value("bob-s-boots"));
        outbox.send();
        assertThat(emails().stream().filter(e -> e.event().equals("REJECTED")).findFirst().orElseThrow().note())
                .isEqualTo("Add what you sell");
        assertThat(emails().stream().filter(e -> e.event().equals("APPLIED") && e.shopId() == bobs).map(SellerEmail::key).distinct())
                .hasSize(2);

        // suspended: closed in the catalog and the page; then reinstated
        decide(janes, "suspend", " ").andExpect(status().isBadRequest());
        decide(janes, "suspend", "Orders not shipped").andExpect(jsonPath("$.status").value("SUSPENDED"));
        decide(janes, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("This shop is suspended: reinstate it instead."));
        mvc.perform(get("/shops/cafe-noir-co")).andExpect(status().isNotFound());
        outbox.send();
        verify(catalog, times(2)).updateSeller(janes, new SellerUpdate("jane", "Café Noir & Co.", "cafe-noir-co", false, false, false));
        decide(janes, "reinstate", null).andExpect(jsonPath("$.status").value("APPROVED"));
        outbox.send();
        assertThat(emails()).extracting(SellerEmail::event).contains("SUSPENDED", "REINSTATED");
        verify(catalog, times(2)).updateSeller(janes, new SellerUpdate("jane", "Café Noir & Co.", "cafe-noir-co", true, false, false));

        // renaming keeps the address; the catalog gets the new name (retried if it was down)
        when(catalog.updateSeller(eq(janes), any())).thenReturn(false, true);
        as(jane, put("/sellers/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Noir Coffee\",\"description\":\"\",\"contactEmail\":\"jane@example.test\"}"))
                .andExpect(jsonPath("$.name").value("Noir Coffee")).andExpect(jsonPath("$.slug").value("cafe-noir-co"))
                .andExpect(jsonPath("$.description").doesNotExist());
        outbox.send();
        as(admin, get("/admin/sellers/" + janes)).andExpect(jsonPath("$.catalogUpToDate").value(false));
        outbox.send();
        verify(catalog, times(2)).updateSeller(janes, new SellerUpdate("jane", "Noir Coffee", "cafe-noir-co", true, false, false));
        as(admin, get("/admin/sellers/" + janes)).andExpect(jsonPath("$.catalogUpToDate").value(true));
        as(carl, put("/sellers/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"noir coffee\",\"contactEmail\":\"c@example.test\"}")).andExpect(status().isConflict());
        assertThat(carls).isPositive();
    }
}
