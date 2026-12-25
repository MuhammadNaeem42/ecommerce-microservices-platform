package com.ujjaval.ecommerce.selleraccountservice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ujjaval.ecommerce.selleraccountservice.dao.nosql.SellerBulkInfoRepository;
import com.ujjaval.ecommerce.selleraccountservice.dao.sql.SellerInfoRepository;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerBulkInfo;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SellerAccountApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SellerInfoRepository sellerInfoRepository;

    @MockBean
    private SellerBulkInfoRepository bulkRepository;

    private final Map<Integer, SellerBulkInfo> mongo = new HashMap<>();

    @BeforeEach
    void setUp() {
        sellerInfoRepository.deleteAll();
        mongo.clear();
        when(bulkRepository.save(any(SellerBulkInfo.class))).thenAnswer(inv -> {
            SellerBulkInfo doc = inv.getArgument(0);
            mongo.put(doc.getId(), doc);
            return doc;
        });
        when(bulkRepository.findById(anyInt())).thenAnswer(inv -> Optional.ofNullable(mongo.get((Integer) inv.getArgument(0))));
    }

    @Test
    void signedInUserCanOpenExactlyOneSellerAccount() throws Exception {
        mvc.perform(post("/sellers").contentType(MediaType.APPLICATION_JSON).content("{\"companyName\":\"Acme\"}"))
                .andExpect(status().isUnauthorized());

        int id = createSeller("alice", "Acme Apparel");
        mvc.perform(get("/sellers/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Acme Apparel"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.rating").value(0.0));

        create("alice", "Second").andExpect(status().isConflict());
        mvc.perform(get("/sellers/me").header("Authorization", bearer("alice")))
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void onlyOwnerCanUpdateSeller() throws Exception {
        int id = createSeller("alice", "Acme");
        mvc.perform(put("/sellers/" + id).header("Authorization", bearer("mallory"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"companyName\":\"Hacked\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/sellers/" + id).header("Authorization", bearer("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"companyName\":\"Acme Ltd\",\"accountType\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Acme Ltd"))
                .andExpect(jsonPath("$.accountType").value(1));
    }

    @Test
    void reviewsUpdateAverageRating() throws Exception {
        int id = createSeller("alice", "Acme");
        review(id, "bob", 5).andExpect(status().isCreated());
        review(id, "carol", 4).andExpect(status().isCreated());
        review(id, "dave", 2).andExpect(status().isCreated());
        review(id, "alice", 5).andExpect(status().isForbidden());
        review(id, "erin", 9).andExpect(status().isBadRequest());

        mvc.perform(get("/sellers/" + id))
                .andExpect(jsonPath("$.rating").value(3.7))
                .andExpect(jsonPath("$.reviewCount").value(3));
        mvc.perform(get("/sellers/" + id + "/reviews"))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].reviewer").value("bob"));
    }

    @Test
    void messagesFormThreadsVisibleOnlyToOwner() throws Exception {
        int id = createSeller("alice", "Acme");
        String body = mvc.perform(post("/sellers/" + id + "/messages").header("Authorization", bearer("bob"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"Sizing\",\"body\":\"Does M fit?\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String threadId = objectMapper.readTree(body).get("threadId").asText();

        mvc.perform(post("/sellers/" + id + "/messages").header("Authorization", bearer("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"threadId\":\"" + threadId + "\",\"subject\":\"Re: Sizing\",\"body\":\"Yes\"}"))
                .andExpect(jsonPath("$.message.msgSeqNum").value(2));

        mvc.perform(get("/sellers/" + id + "/messages").header("Authorization", bearer("bob")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/sellers/" + id + "/messages").header("Authorization", bearer("alice")))
                .andExpect(jsonPath("$['" + threadId + "'].length()").value(2))
                .andExpect(jsonPath("$['" + threadId + "'][0].senderName").value("bob"));
    }

    @Test
    void notificationsRequireInternalKey() throws Exception {
        int id = createSeller("alice", "Acme");
        String json = "{\"severityLevel\":1,\"notificationMsg\":\"Order #12 was delivered\"}";
        mvc.perform(post("/sellers/" + id + "/notifications").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/sellers/" + id + "/notifications").header("X-Internal-Api-Key", "internal-test-key")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
        mvc.perform(get("/sellers/" + id + "/notifications").header("Authorization", bearer("alice")))
                .andExpect(jsonPath("$[0].notificationMsg").value("Order #12 was delivered"));
    }

    @Test
    void unknownSellerIs404() throws Exception {
        mvc.perform(get("/sellers/999")).andExpect(status().isNotFound());
    }

    private int createSeller(String user, String company) throws Exception {
        String body = create(user, company).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asInt();
    }

    private ResultActions create(String user, String company) throws Exception {
        return mvc.perform(post("/sellers").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"companyName\":\"" + company + "\",\"accountType\":0}"));
    }

    private ResultActions review(int sellerId, String user, int rating) throws Exception {
        return mvc.perform(post("/sellers/" + sellerId + "/reviews").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":" + rating + ",\"comment\":\"ok\"}"));
    }

    private static String bearer(String username) {
        return "Bearer " + Jwts.builder().setSubject(username)
                .setExpiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(SignatureAlgorithm.HS256, SECRET.getBytes(StandardCharsets.UTF_8)).compact();
    }
}
