package com.ujjaval.ecommerce.commondataservice;

import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.ujjaval.ecommerce.commondataservice.client.PurchaseClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private PurchaseClient purchases;

    private final String admin = token("boss", "ADMIN");
    private final String user = token("jane", "USER");

    @BeforeEach
    void clean() {
        for (String table : List.of("catalog_review", "catalog_wishlist_item", "catalog_stock_reservation_line", "catalog_stock_reservation", "catalog_product_image",
                "catalog_product", "catalog_banner", "catalog_brand", "catalog_category", "catalog_department")) {
            jdbc.execute("delete from " + table);
        }
    }

    private static String token(String username, String role) {
        return token(username, role, SECRET);
    }

    private static String token(String username, String role, String secret) {
        return Jwts.builder().subject(username).claim("roles", List.of(role)).claim("name", "Jane D.")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private long create(String path, String json) throws Exception {
        String body = as(admin, post(path).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private long taxonomy(String kind, String name, boolean featured) throws Exception {
        return create("/admin/" + kind, """
                {"name":"%s","imageUrl":"https://cdn.example.com/%s.jpg","featured":%s,"position":0}
                """.formatted(name, name.toLowerCase().replace(' ', '-'), featured));
    }

    private long product(String name, long brand, long dept, long cat, String price, int stock, boolean active) throws Exception {
        return create("/admin/products", """
                {"name":"%s","description":"Real product","brandId":%d,"departmentId":%d,"categoryId":%d,
                 "price":%s,"stock":%d,"images":["https://cdn.example.com/%d.jpg"],"active":%s}
                """.formatted(name, brand, dept, cat, price, stock, System.nanoTime(), active));
    }

    @Test
    void storeStartsEmpty() throws Exception {
        mvc.perform(get("/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productCount").value(0))
                .andExpect(jsonPath("$.banners").isEmpty())
                .andExpect(jsonPath("$.newArrivals").isEmpty());
        mvc.perform(get("/products")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/navigation")).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void adminApiRequiresAdminRole() throws Exception {
        mvc.perform(get("/admin/products")).andExpect(status().isUnauthorized());
        as(user, get("/admin/products")).andExpect(status().isForbidden());
        as(admin, get("/admin/products")).andExpect(status().isOk());
        // an ADMIN claim signed with someone else's key is ignored
        as(token("boss", "ADMIN", "forged-secret-forged-secret-forged"), get("/admin/products"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void catalogCreatedByAdminAppearsInStorefront() throws Exception {
        long women = taxonomy("departments", "Women", false);
        long men = taxonomy("departments", "Men", false);
        long dresses = taxonomy("categories", "Summer Dresses", true);
        long shirts = taxonomy("categories", "Shirts", false);
        long acme = taxonomy("brands", "Acme", true);
        long zen = taxonomy("brands", "Zen Wear", false);

        long cheapDress = product("Linen Wrap Dress", acme, women, dresses, "39.99", 10, true);
        product("Silk Maxi Dress", zen, women, dresses, "129.00", 2, true);
        product("Oxford Shirt", acme, men, shirts, "55.50", 0, true);
        long hidden = product("Draft Dress", acme, women, dresses, "10.00", 5, false);
        create("/admin/banners", """
                {"title":"Summer sale","subtitle":"Up to 30% off","imageUrl":"https://cdn.example.com/b.jpg",
                 "linkUrl":"/products?category=summer-dresses","position":1,"active":true}
                """);

        mvc.perform(get("/home"))
                .andExpect(jsonPath("$.productCount").value(3))
                .andExpect(jsonPath("$.banners[0].title").value("Summer sale"))
                .andExpect(jsonPath("$.featuredCategories[0].slug").value("summer-dresses"))
                .andExpect(jsonPath("$.featuredBrands[0].name").value("Acme"))
                .andExpect(jsonPath("$.newArrivals.length()").value(3))
                .andExpect(jsonPath("$.bestSellers").isEmpty());

        mvc.perform(get("/navigation"))
                .andExpect(jsonPath("$[?(@.slug=='women')].categories[0].count").value(contains(2)))
                .andExpect(jsonPath("$[?(@.slug=='men')].brands[0].name").value(contains("Acme")));

        mvc.perform(get("/products").param("department", "women").param("sort", "price_asc"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Linen Wrap Dress"))
                .andExpect(jsonPath("$.items[0].price").value(39.99))
                .andExpect(jsonPath("$.items[1].stock").value(2));
        mvc.perform(get("/products").param("price", "0-50,50-100"))
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/products").param("q", "acme dress"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cheapDress));
        mvc.perform(get("/products").param("q", "100%_"))
                .andExpect(jsonPath("$.total").value(0));

        mvc.perform(get("/filters").param("department", "women").param("brand", "acme"))
                .andExpect(jsonPath("$.departments[?(@.id=='women')].count").value(contains(1)))
                .andExpect(jsonPath("$.departments[?(@.id=='men')].count").value(contains(1)))
                .andExpect(jsonPath("$.brands[?(@.id=='zen-wear')].count").value(contains(1)))
                .andExpect(jsonPath("$.prices[0].count").value(1))
                .andExpect(jsonPath("$.sorts.length()").value(5));

        mvc.perform(get("/products/" + cheapDress))
                .andExpect(jsonPath("$.brand.slug").value("acme"))
                .andExpect(jsonPath("$.category.name").value("Summer Dresses"))
                .andExpect(jsonPath("$.related.length()").value(1));

        // hidden products: not in the storefront, still in the admin list and in lookups (flagged)
        mvc.perform(get("/products/" + hidden)).andExpect(status().isNotFound());
        as(admin, get("/admin/products").param("q", "draft"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].active").value(false));
        mvc.perform(get("/products/lookup").param("ids", cheapDress + "," + hidden + ",999999,abc"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.id==" + hidden + ")].active").value(contains(false)));

        as(admin, get("/admin/inventory").param("lowStockThreshold", "2"))
                .andExpect(jsonPath("$.outOfStock").value(1))
                .andExpect(jsonPath("$.lowStock").value(2))
                .andExpect(jsonPath("$.lowStockProducts[0].name").value("Oxford Shirt"));
    }

    @Test
    void recommendationsFavourWhatWasViewedLast() throws Exception {
        long men = taxonomy("departments", "Men", false);
        long women = taxonomy("departments", "Women", false);
        long jeans = taxonomy("categories", "Jeans", false);
        long jackets = taxonomy("categories", "Jackets", false);
        long tees = taxonomy("categories", "Tees", false);
        long north = taxonomy("brands", "Northloom", false);
        long harbor = taxonomy("brands", "Harbor", false);

        long slim = product("Slim jeans", north, men, jeans, "60", 5, true);
        long straight = product("Straight jeans", harbor, men, jeans, "55", 5, true);  // same category and department
        long jacket = product("Field jacket", north, men, jackets, "90", 5, true);     // same brand and department
        long womens = product("High-rise jeans", harbor, women, jeans, "58", 5, true); // same category only
        long tee = product("Pocket tee", harbor, women, tees, "20", 5, true);          // nothing in common with slim
        product("Sold out jeans", north, men, jeans, "50", 0, true);
        product("Hidden jeans", north, men, jeans, "50", 5, false);

        mvc.perform(get("/recommendations").param("basedOn", String.valueOf(slim)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains((int) straight, (int) womens, (int) jacket)));

        // the tee was viewed last, so the Harbor women's jeans move to the top
        mvc.perform(get("/recommendations").param("basedOn", tee + "," + slim))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) womens, (int) straight, (int) jacket)));
        mvc.perform(get("/recommendations").param("basedOn", tee + "," + slim).param("exclude", String.valueOf(womens))
                        .param("limit", "1"))
                .andExpect(jsonPath("$.items[*].id").value(contains((int) straight)));
        mvc.perform(get("/recommendations").param("basedOn", "abc"))
                .andExpect(jsonPath("$.items").isEmpty());

        // the product page uses the same ranking
        mvc.perform(get("/products/" + slim))
                .andExpect(jsonPath("$.related[*].id").value(contains((int) straight, (int) womens, (int) jacket)));
    }

    @Test
    void taxonomyRulesAreEnforced() throws Exception {
        long women = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        product("Tee", brand, women, cat, "20", 1, true);

        as(admin, post("/admin/brands").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"acme\"}"))
                .andExpect(status().isConflict());
        as(admin, delete("/admin/brands/" + brand)).andExpect(status().isConflict());
        as(admin, get("/admin/brands")).andExpect(jsonPath("$[0].productCount").value(1));

        as(admin, put("/admin/categories/" + cat).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Tops & Tees\",\"featured\":true}"))
                .andExpect(jsonPath("$.slug").value("tops-tees"));

        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"","brandId":%d,"departmentId":%d,"categoryId":%d,"price":-1,"stock":-5,
                 "images":["javascript:alert(1)"],"active":true}
                """.formatted(brand, women, cat)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.name").exists())
                .andExpect(jsonPath("$.details.price").exists())
                .andExpect(jsonPath("$.details.stock").exists());
        as(admin, post("/admin/banners").contentType(MediaType.APPLICATION_JSON)
                .content("{\"imageUrl\":\"https://x.example/b.jpg\",\"linkUrl\":\"javascript:alert(1)\",\"active\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadedImagesAreValidatedAndServed() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        String body = as(admin, multipart("/admin/uploads")
                .file(new MockMultipartFile("file", "photo.png", "image/png", png)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(matchesPattern("/images/[0-9a-f-]{36}\\.png")))
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.url");
        mvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(png));

        // a script renamed to .png is refused because its bytes are not an image
        as(admin, multipart("/admin/uploads")
                .file(new MockMultipartFile("file", "evil.png", "image/png", "<script>alert(1)</script>".getBytes())))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(multipart("/admin/uploads").file(new MockMultipartFile("file", "a.png", "image/png", png)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void stockReservationsAreAtomicAndIdempotent() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        long a = product("Top A", brand, dept, cat, "20", 3, true);
        long b = product("Top B", brand, dept, cat, "25", 1, true);

        String reserve = """
                {"orderRef":"order-1","items":[{"productId":%d,"quantity":2},{"productId":%d,"quantity":1}]}
                """.formatted(a, b);
        mvc.perform(post("/internal/stock/reserve").contentType(MediaType.APPLICATION_JSON).content(reserve))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/stock/reserve").header("X-Internal-Api-Key", "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content(reserve))
                .andExpect(status().isUnauthorized());
        as(admin, post("/internal/stock/reserve").contentType(MediaType.APPLICATION_JSON).content(reserve))
                .andExpect(status().isForbidden());

        for (int i = 0; i < 2; i++) { // the retry must not take stock twice
            mvc.perform(post("/internal/stock/reserve").header("X-Internal-Api-Key", "internal-test-key")
                            .contentType(MediaType.APPLICATION_JSON).content(reserve))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("RESERVED"));
        }
        mvc.perform(get("/products/lookup").param("ids", a + "," + b))
                .andExpect(jsonPath("$[?(@.id==" + a + ")].stock").value(contains(1)))
                .andExpect(jsonPath("$[?(@.id==" + b + ")].stock").value(contains(0)));
        mvc.perform(get("/home")).andExpect(jsonPath("$.bestSellers[0].id").value(a));

        // all or nothing: A has 1 left (ok) but B has none, so A must stay at 1
        mvc.perform(post("/internal/stock/reserve").header("X-Internal-Api-Key", "internal-test-key")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"orderRef":"order-2","items":[{"productId":%d,"quantity":1},{"productId":%d,"quantity":1}]}
                                """.formatted(a, b)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['" + b + "']").value("Requested 1, available 0"));
        mvc.perform(get("/products/lookup").param("ids", String.valueOf(a)))
                .andExpect(jsonPath("$[0].stock").value(1));

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/internal/stock/release").header("X-Internal-Api-Key", "internal-test-key")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"orderRef\":\"order-1\"}"))
                    .andExpect(jsonPath("$.status").value("RELEASED"));
        }
        mvc.perform(get("/products/lookup").param("ids", a + "," + b))
                .andExpect(jsonPath("$[?(@.id==" + a + ")].stock").value(contains(3)))
                .andExpect(jsonPath("$[?(@.id==" + b + ")].stock").value(contains(1)));
    }

    @Test
    void customersSaveProductsForLater() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Dresses", false);
        long brand = taxonomy("brands", "Acme", false);
        long dress = product("Linen Wrap Dress", brand, dept, cat, "39.99", 3, true);
        long skirt = product("Pleated Skirt", brand, dept, cat, "25.00", 0, true);
        long draft = product("Draft Top", brand, dept, cat, "10.00", 5, false);

        mvc.perform(get("/wishlist")).andExpect(status().isUnauthorized());
        mvc.perform(put("/wishlist/" + dress)).andExpect(status().isUnauthorized());

        as(user, put("/wishlist/" + dress)).andExpect(status().isNoContent());
        as(user, put("/wishlist/" + dress)).andExpect(status().isNoContent()); // twice is harmless
        as(user, put("/wishlist/" + skirt)).andExpect(status().isNoContent());
        as(user, put("/wishlist/" + draft)).andExpect(status().isNotFound());
        as(user, put("/wishlist/999999")).andExpect(status().isNotFound());

        as(user, get("/wishlist")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(skirt)) // newest first
                .andExpect(jsonPath("$[0].inStock").value(false))
                .andExpect(jsonPath("$[1].name").value("Linen Wrap Dress"));
        // each customer has their own list
        as(token("sam", "USER"), get("/wishlist")).andExpect(jsonPath("$").isEmpty());

        // hiding a product takes it off the list; showing it again brings it back
        String hide = """
                {"name":"Linen Wrap Dress","description":"Real product","brandId":%d,"departmentId":%d,"categoryId":%d,
                 "price":39.99,"stock":3,"images":["https://cdn.example.com/x.jpg"],"active":%s}
                """;
        as(admin, put("/admin/products/" + dress).contentType(MediaType.APPLICATION_JSON)
                .content(hide.formatted(brand, dept, cat, false))).andExpect(status().isOk());
        as(user, get("/wishlist")).andExpect(jsonPath("$.length()").value(1));
        as(admin, put("/admin/products/" + dress).contentType(MediaType.APPLICATION_JSON)
                .content(hide.formatted(brand, dept, cat, true))).andExpect(status().isOk());
        as(user, get("/wishlist")).andExpect(jsonPath("$.length()").value(2));

        as(user, delete("/wishlist/" + skirt)).andExpect(status().isNoContent());
        as(user, delete("/wishlist/" + skirt)).andExpect(status().isNoContent());
        // deleting a product removes it from every list
        as(admin, delete("/admin/products/" + dress)).andExpect(status().isNoContent());
        as(user, get("/wishlist")).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void onlyCustomersWhoReceivedAProductCanReviewIt() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Dresses", false);
        long brand = taxonomy("brands", "Acme", false);
        long dress = product("Linen Wrap Dress", brand, dept, cat, "39.99", 3, true);
        long skirt = product("Pleated Skirt", brand, dept, cat, "25.00", 3, true);
        String sam = token("sam", "USER");
        when(purchases.hasReceived(any(), any())).thenReturn(PurchaseClient.Answer.NO);
        when(purchases.hasReceived(eq("jane"), eq(dress))).thenReturn(PurchaseClient.Answer.YES);
        when(purchases.hasReceived(eq("sam"), eq(dress))).thenReturn(PurchaseClient.Answer.YES);

        mvc.perform(get("/products/" + dress + "/reviews")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.count").value(0))
                .andExpect(jsonPath("$.summary.average").value(nullValue()));
        mvc.perform(get("/products/" + dress + "/reviews/mine")).andExpect(status().isUnauthorized());
        mvc.perform(put("/products/" + dress + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}")).andExpect(status().isUnauthorized());

        // not delivered yet: no review
        as(user, get("/products/" + skirt + "/reviews/mine"))
                .andExpect(jsonPath("$.canReview").value(false))
                .andExpect(jsonPath("$.reason").value(containsString("delivered")));
        as(user, put("/products/" + skirt + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":1}")).andExpect(status().isForbidden());
        // payment-service down: say so rather than refuse
        when(purchases.hasReceived(eq("jane"), eq(skirt))).thenReturn(PurchaseClient.Answer.UNKNOWN);
        as(user, put("/products/" + skirt + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":1}")).andExpect(status().isServiceUnavailable());

        as(user, get("/products/" + dress + "/reviews/mine"))
                .andExpect(jsonPath("$.canReview").value(true))
                .andExpect(jsonPath("$.review").value(nullValue()));
        as(user, put("/products/" + dress + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":6}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.rating").exists());
        as(user, put("/products/" + dress + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":4,\"title\":\"  Lovely fabric \",\"body\":\"Runs a little small.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author").value("Jane D."))
                .andExpect(jsonPath("$.title").value("Lovely fabric"));
        // writing again edits the same review
        as(user, put("/products/" + dress + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5,\"title\":\"Lovely fabric\",\"body\":\"\"}")).andExpect(status().isOk());
        as(sam, put("/products/" + dress + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":2,\"body\":\"Colour faded after one wash.\"}")).andExpect(status().isOk());

        mvc.perform(get("/products/" + dress + "/reviews")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.count").value(2))
                .andExpect(jsonPath("$.summary.average").value(3.5))
                .andExpect(jsonPath("$.summary.distribution[4]").value(1))
                .andExpect(jsonPath("$.summary.distribution[1]").value(1))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].rating").value(2)) // newest first: sam wrote after jane
                .andExpect(jsonPath("$.items[1].body").value(nullValue())) // an empty body is stored as none
                .andExpect(jsonPath("$.items[*].author").value(everyItem(not(anyOf(is("jane"), is("sam"))))));
        mvc.perform(get("/products/" + dress + "/reviews").param("sort", "lowest"))
                .andExpect(jsonPath("$.items[0].rating").value(2));
        mvc.perform(get("/products/" + dress))
                .andExpect(jsonPath("$.rating").value(3.5)).andExpect(jsonPath("$.reviewCount").value(2));
        mvc.perform(get("/products").param("sort", "top_rated"))
                .andExpect(jsonPath("$.items[0].id").value(dress))
                .andExpect(jsonPath("$.items[0].reviewCount").value(2))
                .andExpect(jsonPath("$.items[1].rating").value(nullValue()));

        // moderation: a hidden review is neither shown nor counted
        as(user, get("/admin/reviews")).andExpect(status().isForbidden());
        String list = as(admin, get("/admin/reviews").param("q", "faded")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].username").value("sam"))
                .andExpect(jsonPath("$.items[0].productName").value("Linen Wrap Dress"))
                .andReturn().getResponse().getContentAsString();
        long samReview = ((Number) JsonPath.read(list, "$.items[0].id")).longValue();
        as(admin, patch("/admin/reviews/" + samReview).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":true}")).andExpect(status().isNoContent());
        mvc.perform(get("/products/" + dress + "/reviews"))
                .andExpect(jsonPath("$.summary.count").value(1))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/products/" + dress)).andExpect(jsonPath("$.rating").value(5.0));
        as(admin, get("/admin/reviews").param("hidden", "true")).andExpect(jsonPath("$.total").value(1));

        // customers can delete their own review; the rating follows
        as(user, delete("/products/" + dress + "/reviews/mine")).andExpect(status().isNoContent());
        mvc.perform(get("/products/" + dress))
                .andExpect(jsonPath("$.rating").value(nullValue())).andExpect(jsonPath("$.reviewCount").value(0));
        as(admin, delete("/admin/reviews/" + samReview)).andExpect(status().isNoContent());
        as(admin, get("/admin/reviews")).andExpect(jsonPath("$.total").value(0));
    }
}
