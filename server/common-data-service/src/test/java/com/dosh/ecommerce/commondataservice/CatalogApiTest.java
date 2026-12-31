package com.dosh.ecommerce.commondataservice;

import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.dosh.ecommerce.commondataservice.client.ProductEventsClient;
import org.mockito.ArgumentCaptor;
import com.dosh.ecommerce.commondataservice.service.LowStockAlerts;
import com.dosh.ecommerce.commondataservice.service.StockAlertService;
import com.dosh.ecommerce.commondataservice.client.NotificationClient;
import com.dosh.ecommerce.commondataservice.repository.ProductDeletionRepository;
import com.dosh.ecommerce.commondataservice.service.ProductDeletions;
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
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

    @Autowired
    private ProductDeletions deletions;

    @Autowired
    private ProductDeletionRepository pendingDeletions;

    @MockitoBean
    private ProductEventsClient events;

    @MockitoBean
    private NotificationClient notifications;

    @Autowired
    private StockAlertService stockAlerts;

    @Autowired
    private LowStockAlerts lowStock;

    private final String admin = token("boss", "ADMIN");
    private final String user = token("jane", "USER");

    @BeforeEach
    void clean() {
        for (String table : List.of("catalog_stock_alert", "catalog_low_stock_notice", "catalog_product_deletion", "catalog_stock_reservation_line", "catalog_stock_reservation", "catalog_product_image",
                "catalog_product_variant", "catalog_product", "catalog_seller", "catalog_banner", "catalog_brand", "catalog_category_department", "catalog_category", "catalog_department")) {
            jdbc.execute("delete from " + table);
        }
    }

    private static String token(String username, String role) {
        return token(username, role, SECRET);
    }

    private static String token(String username, String role, String secret) {
        return Jwts.builder().subject(username).claim("roles", List.of(role)).claim("name", "Jane D.")
                .expiration(new Date(System.currentTimeMillis() + 3_600_000)) // an hour: built before a possibly slow Spring start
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

    private void shop(long id, String owner, String name, String slug, boolean open) throws Exception {
        mvc.perform(put("/internal/sellers/" + id).header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"ownerUsername":"%s","name":"%s","slug":"%s","active":%s}""".formatted(owner, name, slug, open)))
                .andExpect(status().isNoContent());
    }

    private static String productJson(String name, long brand, long dept, long cat, String price, boolean active) {
        return """
                {"name":"%s","description":"Made by hand","brandId":%d,"departmentId":%d,"categoryId":%d,
                 "price":%s,"stock":3,"images":["https://cdn.example.com/%s.jpg"],"active":%s}
                """.formatted(name, brand, dept, cat, price, name.toLowerCase().replace(' ', '-'), active);
    }

    @Test
    void marketplaceSellersManageOnlyTheirOwnProducts() throws Exception {
        long women = taxonomy("departments", "Women", false);
        long mugs = taxonomy("categories", "Mugs", false);
        long acme = taxonomy("brands", "Acme", false);
        long storeOwn = product("Store Mug", acme, women, mugs, "40.00", 5, true);
        String jane = user;
        String bob = token("bob", "USER");
        String mugJson = productJson("Noir Mug", acme, women, mugs, "25.00", true);

        // signed in, with a shop that is open
        mvc.perform(get("/seller/products")).andExpect(status().isUnauthorized());
        mvc.perform(put("/internal/sellers/7").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        as(jane, post("/seller/products").contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isForbidden());
        shop(7, "jane", "Noir Coffee", "noir-coffee", false); // applied, not approved yet
        as(jane, post("/seller/products").contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Your shop isn't open, so its products can't be changed."));
        as(jane, get("/seller/products")).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));

        shop(7, "jane", "Noir Coffee", "noir-coffee", true);
        shop(8, "bob", "Bob's Boots", "bob-s-boots", true);
        as(jane, get("/seller/brands")).andExpect(jsonPath("$[0].name").value("Acme")).andExpect(jsonPath("$[0].count").doesNotExist());
        String created = as(jane, post("/seller/products").contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seller.name").value("Noir Coffee"))
                .andExpect(jsonPath("$.seller.open").value(true))
                .andReturn().getResponse().getContentAsString();
        long mug = ((Number) JsonPath.read(created, "$.id")).longValue();
        String draftBody = as(jane, post("/seller/products").contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("Draft Mug", acme, women, mugs, "9.00", false)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long draft = ((Number) JsonPath.read(draftBody, "$.id")).longValue();
        as(bob, post("/seller/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Hiking Boot", acme, women, mugs, "80.00", true))).andExpect(status().isCreated());

        // shoppers see who sells it, and each shop's products
        mvc.perform(get("/products/" + mug)).andExpect(jsonPath("$.seller.name").value("Noir Coffee"))
                .andExpect(jsonPath("$.seller.slug").value("noir-coffee"));
        mvc.perform(get("/products/" + storeOwn)).andExpect(jsonPath("$.seller").doesNotExist());
        mvc.perform(get("/products").param("seller", "noir-coffee"))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value("Noir Mug"));
        mvc.perform(get("/products")).andExpect(jsonPath("$.total").value(3));
        mvc.perform(get("/filters").param("seller", "noir-coffee")).andExpect(jsonPath("$.brands[0].count").value(1));

        // a seller sees and changes only their own products
        as(jane, get("/seller/products")).andExpect(jsonPath("$.total").value(2));
        as(bob, get("/seller/products")).andExpect(jsonPath("$.total").value(1));
        as(bob, get("/seller/products/" + mug)).andExpect(status().isNotFound());
        as(bob, put("/seller/products/" + mug).contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isNotFound());
        as(bob, delete("/seller/products/" + mug)).andExpect(status().isNotFound());
        as(jane, put("/seller/products/" + storeOwn).contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isNotFound());
        as(jane, put("/seller/products/" + mug).contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("Noir Mug", acme, women, mugs, "30.00", true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(30.00));
        as(jane, get("/seller/summary")).andExpect(jsonPath("$.products").value(2)).andExpect(jsonPath("$.forSale").value(1))
                .andExpect(jsonPath("$.hidden").value(1)).andExpect(jsonPath("$.lowStock").value(0))
                .andExpect(jsonPath("$.lowStockThreshold").value(2));
        as(jane, get("/seller/products").param("maxStock", "3")).andExpect(jsonPath("$.total").value(2));
        as(bob, get("/seller/summary")).andExpect(jsonPath("$.products").value(1));
        as(token("carl", "USER"), get("/seller/summary")).andExpect(status().isForbidden()); // no shop
        as(admin, get("/admin/products").param("seller", "store")).andExpect(jsonPath("$.total").value(1));
        as(admin, get("/admin/products").param("seller", "shops")).andExpect(jsonPath("$.total").value(3));
        as(admin, get("/admin/products").param("seller", "7")).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].seller").value("Noir Coffee"));

        // suspended: its products are hidden and stay so; the seller can look but not change
        shop(7, "jane", "Noir Coffee", "noir-coffee", false);
        mvc.perform(get("/products/" + mug)).andExpect(status().isNotFound());
        mvc.perform(get("/products").param("seller", "noir-coffee")).andExpect(jsonPath("$.total").value(0));
        as(jane, get("/seller/products")).andExpect(jsonPath("$.total").value(2));
        as(jane, put("/seller/products/" + mug).contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isForbidden());
        as(jane, delete("/seller/products/" + mug)).andExpect(status().isForbidden());
        as(admin, get("/admin/products/" + mug)).andExpect(jsonPath("$.seller.open").value(false))
                .andExpect(jsonPath("$.seller.pausedWithShop").value(true)).andExpect(jsonPath("$.active").value(false));
        as(admin, put("/admin/products/" + mug).contentType(MediaType.APPLICATION_JSON).content(mugJson))
                .andExpect(status().isConflict());
        as(admin, put("/admin/products/" + mug).contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Noir Mug", acme, women, mugs, "28.00", false))).andExpect(status().isOk());

        // reinstated (and renamed): what the shop had on sale is back; what its seller had hidden is not
        shop(7, "jane", "Noir Coffee & Co", "noir-coffee", true);
        mvc.perform(get("/products/" + mug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.seller.name").value("Noir Coffee & Co")).andExpect(jsonPath("$.price").value(28.00));
        mvc.perform(get("/products/" + draft)).andExpect(status().isNotFound());
        as(jane, delete("/seller/products/" + mug)).andExpect(status().isNoContent());
        mvc.perform(get("/products").param("seller", "noir-coffee")).andExpect(jsonPath("$.total").value(0));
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
                .andExpect(jsonPath("$[?(@.id==" + hidden + ")].active").value(contains(false)))
                // checkout keeps each item's category, for marketplace commission by category
                .andExpect(jsonPath("$[?(@.id==" + cheapDress + ")].category.id").value(contains(notNullValue())))
                .andExpect(jsonPath("$[?(@.id==" + cheapDress + ")].category.name").value(contains(notNullValue())));

        as(admin, get("/admin/inventory").param("lowStockThreshold", "2"))
                .andExpect(jsonPath("$.outOfStock").value(1))
                .andExpect(jsonPath("$.lowStock").value(2))
                .andExpect(jsonPath("$.lowStockItems[0].name").value("Oxford Shirt"));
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

    private ResultActions json(String token, AbstractMockHttpServletRequestBuilder<?> request, String body) throws Exception {
        return as(token, request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void shopState(long id, String owner, String name, String slug, boolean holiday, boolean verified) throws Exception {
        mvc.perform(put("/internal/sellers/" + id).header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"ownerUsername":"%s","name":"%s","slug":"%s","active":true,"onHoliday":%s,"verified":%s}"""
                        .formatted(owner, name, slug, holiday, verified)))
                .andExpect(status().isNoContent());
    }

    @Test
    void aShopOnHolidayHidesItsProductsButCanStillChangeThem() throws Exception {
        long women = taxonomy("departments", "Women", false);
        long mugs = taxonomy("categories", "Mugs", false);
        long acme = taxonomy("brands", "Acme", false);
        shopState(6, "jane", "Jane's Mugs", "janes-mugs", false, false);
        long mug = ((Number) JsonPath.read(as(user, post("/seller/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Holiday Mug", acme, women, mugs, "12.00", true))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        mvc.perform(get("/products/" + mug)).andExpect(status().isOk()).andExpect(jsonPath("$.sellerVerified").value(false));

        // on holiday: hidden from shoppers
        shopState(6, "jane", "Jane's Mugs", "janes-mugs", true, false);
        mvc.perform(get("/products/" + mug)).andExpect(status().isNotFound());
        // the seller can still change products; what they save stays hidden until they are back
        as(user, put("/seller/products/" + mug).contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Holiday Mug, glazed", acme, women, mugs, "14.00", true))).andExpect(status().isOk());
        long newOne = ((Number) JsonPath.read(as(user, post("/seller/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("New Mug", acme, women, mugs, "9.00", true))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        long hidden = ((Number) JsonPath.read(as(user, post("/seller/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Hidden Mug", acme, women, mugs, "9.00", false))).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        mvc.perform(get("/products/" + newOne)).andExpect(status().isNotFound());
        mvc.perform(get("/products")).andExpect(jsonPath("$.total").value(0));

        // back, and verified: on sale again (but not what the seller hid themselves)
        shopState(6, "jane", "Jane's Mugs", "janes-mugs", false, true);
        mvc.perform(get("/products/" + mug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Holiday Mug, glazed"))
                .andExpect(jsonPath("$.sellerVerified").value(true));
        mvc.perform(get("/products/" + newOne)).andExpect(status().isOk());
        mvc.perform(get("/products/" + hidden)).andExpect(status().isNotFound());
    }

    @Test
    void storesSellAllKindsOfGoodsWithCategoriesPerDepartment() throws Exception {
        long women = taxonomy("departments", "Women", false);
        long electronics = taxonomy("departments", "Electronics", false);
        long garden = taxonomy("departments", "Garden", false);
        long phones = create("/admin/categories", "{\"name\":\"Phones\",\"departmentIds\":[%d]}".formatted(electronics));
        long gifts = taxonomy("categories", "Gifts", false); // no departments: offered under every one
        as(admin, get("/admin/categories"))
                .andExpect(jsonPath("$[?(@.name=='Phones')].departmentIds[0]").value(contains((int) electronics)))
                .andExpect(jsonPath("$[?(@.name=='Gifts')].departmentIds.length()").value(contains(0)));

        // a phone can't be filed under Women
        json(admin, post("/admin/products"), """
                {"name":"Phone","brandName":"Nokia","departmentId":%d,"categoryId":%d,"price":199,"stock":3,
                 "images":["https://cdn.example.com/p.jpg"]}""".formatted(women, phones))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.categoryId").value("Not in Women"));
        // a brand the store doesn't have yet is added with the product, and reused by name
        long phone = create("/admin/products", """
                {"name":"Phone","brandName":"  Nokia ","departmentId":%d,"categoryId":%d,"price":199,"stock":3,
                 "images":["https://cdn.example.com/p.jpg"]}""".formatted(electronics, phones));
        create("/admin/products", """
                {"name":"Gift card","brandName":"nokia","departmentId":%d,"categoryId":%d,"price":25,"stock":9,
                 "images":["https://cdn.example.com/g.jpg"]}""".formatted(electronics, gifts));
        as(admin, get("/admin/brands"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Nokia"))
                .andExpect(jsonPath("$[0].productCount").value(2));
        as(admin, get("/admin/products/" + phone)).andExpect(jsonPath("$.brandId").isNumber());
        json(admin, post("/admin/products"), """
                {"name":"Nameless","brandName":"  ","departmentId":%d,"categoryId":%d,"price":5,"stock":1,
                 "images":["https://cdn.example.com/n.jpg"]}""".formatted(electronics, gifts))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.brandId").exists());

        // the storefront's menu shows departments once something is on sale in them
        mvc.perform(get("/navigation"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Electronics"))
                .andExpect(jsonPath("$[0].categories.length()").value(2));

        // sellers see which departments each category belongs to
        shop(5, "jane", "Jane's Gadgets", "janes-gadgets", true);
        as(user, get("/seller/categories"))
                .andExpect(jsonPath("$[?(@.name=='Phones')].departmentIds[0]").value(contains((int) electronics)));

        // changing a category's departments; leaving them out keeps them; a removed department frees its categories
        json(admin, put("/admin/categories/" + phones), "{\"name\":\"Mobile phones\",\"departmentIds\":[%d,%d]}".formatted(electronics, garden))
                .andExpect(jsonPath("$.departmentIds.length()").value(2));
        json(admin, put("/admin/categories/" + phones), "{\"name\":\"Mobile phones\"}")
                .andExpect(jsonPath("$.departmentIds.length()").value(2));
        json(admin, post("/admin/categories"), "{\"name\":\"Tools\",\"departmentIds\":[999999]}").andExpect(status().isBadRequest());
        as(admin, delete("/admin/departments/" + garden)).andExpect(status().isNoContent());
        as(admin, get("/admin/categories"))
                .andExpect(jsonPath("$[?(@.name=='Mobile phones')].departmentIds[0]").value(contains((int) electronics)));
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

    private String productJson(String name, long brand, long dept, long cat, String variants) {
        return """
                {"name":"%s","description":"Real product","brandId":%d,"departmentId":%d,"categoryId":%d,
                 "price":"30.00","stock":0,"images":["https://cdn.example.com/%d.jpg"],"active":true,"variants":%s}
                """.formatted(name, brand, dept, cat, System.nanoTime(), variants);
    }

    private ResultActions alert(String json) throws Exception {
        return mvc.perform(post("/stock-alerts").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private List<NotificationClient.BackInStockEmail> sentAlerts() {
        ArgumentCaptor<NotificationClient.BackInStockEmail> sent = ArgumentCaptor.forClass(NotificationClient.BackInStockEmail.class);
        verify(notifications, atLeast(0)).backInStock(sent.capture());
        return sent.getAllValues();
    }

    private List<NotificationClient.LowStockEmail> lowStockEmails() {
        ArgumentCaptor<NotificationClient.LowStockEmail> sent = ArgumentCaptor.forClass(NotificationClient.LowStockEmail.class);
        verify(notifications, atLeast(0)).lowStock(sent.capture());
        return sent.getAllValues();
    }

    @Test
    void staffAreToldOnceWhenAProductOrSizeRunsLow() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        String teeJson = productJson("Cotton Tee", brand, dept, cat,
                "[{\"color\":\"Black\",\"size\":\"M\",\"stock\":1},{\"color\":\"Black\",\"size\":\"L\",\"stock\":10}]");
        String body = as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(teeJson))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tee = ((Number) JsonPath.read(body, "$.id")).longValue();
        long m = ((Number) JsonPath.read(body, "$.variants[0].id")).longValue();
        long l = ((Number) JsonPath.read(body, "$.variants[1].id")).longValue();
        String toteJson = productJson("Canvas Tote", brand, dept, cat, "[]").replace("\"stock\":0", "\"stock\":2");
        long tote = ((Number) JsonPath.read(as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(toteJson))
                .andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Wool Scarf", brand, dept, cat, "[]").replace("\"stock\":0", "\"stock\":50"))).andExpect(status().isCreated());
        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON)
                .content(productJson("Draft Hat", brand, dept, cat, "[]").replace("\"active\":true", "\"active\":false"))).andExpect(status().isCreated());

        // the dashboard uses the same threshold (2 in tests) and counts sizes, not product totals
        as(admin, get("/admin/inventory"))
                .andExpect(jsonPath("$.lowStockThreshold").value(2))
                .andExpect(jsonPath("$.lowStock").value(2))
                .andExpect(jsonPath("$.lowStockItems[0].name").value("Cotton Tee"))
                .andExpect(jsonPath("$.lowStockItems[0].option").value("Black, M"))
                .andExpect(jsonPath("$.lowStockItems[1].name").value("Canvas Tote"));

        // notification-service is down for the first person: nothing is marked, all of it is tried again
        when(notifications.lowStock(any())).thenReturn(false, true);
        assertThat(lowStock.check()).isZero();
        assertThat(lowStock.check()).isEqualTo(2);
        List<NotificationClient.LowStockEmail> sent = lowStockEmails();
        assertThat(sent).extracting(NotificationClient.LowStockEmail::to)
                .containsExactly("owner@example.test", "owner@example.test", "staff@example.test");
        assertThat(sent.get(1).key()).isEqualTo(sent.get(0).key()).isNotEqualTo(sent.get(2).key()).startsWith("low-stock-");
        NotificationClient.LowStockEmail email = sent.get(1);
        assertThat(email.threshold()).isEqualTo(2);
        assertThat(email.alreadyLow()).isZero();
        assertThat(email.items()).extracting(NotificationClient.LowStockItem::name, NotificationClient.LowStockItem::option,
                NotificationClient.LowStockItem::stock).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Cotton Tee", "Black, M", 1),
                org.assertj.core.groups.Tuple.tuple("Canvas Tote", null, 2));

        // told once: selling the last one does not send another
        as(admin, put("/admin/products/" + tote).contentType(MediaType.APPLICATION_JSON).content(toteJson.replace("\"stock\":2", "\"stock\":0")))
                .andExpect(status().isOk());
        assertThat(lowStock.check()).isZero();

        // restocked above the threshold, then low again: a new email, which says the tote was already low
        String teeWith = productJson("Cotton Tee", brand, dept, cat,
                "[{\"id\":%d,\"color\":\"Black\",\"size\":\"M\",\"stock\":%%d},{\"id\":%d,\"color\":\"Black\",\"size\":\"L\",\"stock\":10}]".formatted(m, l));
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(teeWith.formatted(5))).andExpect(status().isOk());
        assertThat(lowStock.check()).isZero();
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(teeWith.formatted(0))).andExpect(status().isOk());
        assertThat(lowStock.check()).isEqualTo(1);
        NotificationClient.LowStockEmail again = lowStockEmails().getLast();
        assertThat(again.items()).hasSize(1);
        assertThat(again.items().getFirst().stock()).isZero();
        assertThat(again.alreadyLow()).isEqualTo(1);

        // a deleted product is forgotten
        as(admin, delete("/admin/products/" + tote)).andExpect(status().isNoContent());
        lowStock.check();
        assertThat(jdbc.queryForObject("select count(*) from catalog_low_stock_notice", Long.class)).isEqualTo(1);
    }

    @Test
    void shoppersAreEmailedOnceWhenASoldOutSizeIsBack() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        String body = as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(productJson("Cotton Tee",
                brand, dept, cat, "[{\"color\":\"Black\",\"size\":\"M\",\"stock\":0},{\"color\":\"Black\",\"size\":\"L\",\"stock\":2}]")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tee = ((Number) JsonPath.read(body, "$.id")).longValue();
        long m = ((Number) JsonPath.read(body, "$.variants[0].id")).longValue();
        long l = ((Number) JsonPath.read(body, "$.variants[1].id")).longValue();
        when(notifications.backInStock(any())).thenReturn(false, true);

        String wantM = "{\"productId\":%d,\"variantId\":%d,\"email\":\" Ann@Example.com \"}".formatted(tee, m);
        alert(wantM).andExpect(status().isAccepted()).andExpect(jsonPath("$.alreadyWaiting").value(false));
        alert(wantM).andExpect(status().isAccepted()).andExpect(jsonPath("$.alreadyWaiting").value(true));
        alert("{\"productId\":%d,\"variantId\":%d,\"email\":\"ann@example.com\"}".formatted(tee, l))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("It's in stock now. Reload the page to buy it."));
        alert("{\"productId\":%d,\"email\":\"ann@example.com\"}".formatted(tee))
                .andExpect(status().isConflict()); // some sizes are in stock
        alert("{\"productId\":%d,\"variantId\":99999,\"email\":\"ann@example.com\"}".formatted(tee)).andExpect(status().isBadRequest());
        alert("{\"productId\":%d,\"variantId\":%d,\"email\":\"not an email\"}".formatted(tee, m))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.email").value("Enter a valid email"));
        alert("{\"productId\":99999,\"email\":\"ann@example.com\"}").andExpect(status().isNotFound());
        as(admin, get("/admin/products/" + tee)).andExpect(jsonPath("$.waitingForStock").value(1));

        stockAlerts.sendDue(); // still sold out
        verify(notifications, never()).backInStock(any());

        String restockM = productJson("Cotton Tee", brand, dept, cat,
                "[{\"id\":%d,\"color\":\"Black\",\"size\":\"M\",\"stock\":4},{\"id\":%d,\"color\":\"Black\",\"size\":\"L\",\"stock\":2}]".formatted(m, l));
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(restockM)).andExpect(status().isOk());
        stockAlerts.sendDue(); // notification-service is down: kept for the next run
        stockAlerts.sendDue();
        stockAlerts.sendDue(); // sent once only
        List<NotificationClient.BackInStockEmail> sent = sentAlerts();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(1).key()).isEqualTo(sent.get(0).key()).startsWith("stock-alert-");
        assertThat(sent.get(1).to()).isEqualTo("ann@example.com");
        assertThat(sent.get(1).product().name()).isEqualTo("Cotton Tee");
        assertThat(sent.get(1).product().brand()).isEqualTo("Acme");
        assertThat(sent.get(1).product().option()).isEqualTo("Black, M");
        as(admin, get("/admin/products/" + tee)).andExpect(jsonPath("$.waitingForStock").value(0));

        // it sells out again and she asks again: a new wait, and a new email when it is back
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(restockM.replace("\"stock\":4", "\"stock\":0")))
                .andExpect(status().isOk());
        alert(wantM).andExpect(jsonPath("$.alreadyWaiting").value(false));
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(restockM)).andExpect(status().isOk());
        stockAlerts.sendDue();
        assertThat(sentAlerts()).hasSize(3);
        assertThat(sentAlerts().get(2).key()).isNotEqualTo(sent.get(0).key());

        // a deleted product's waiting list is dropped
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(restockM.replace("\"stock\":4", "\"stock\":0")))
                .andExpect(status().isOk());
        alert(wantM).andExpect(status().isAccepted());
        as(admin, delete("/admin/products/" + tee)).andExpect(status().is2xxSuccessful());
        stockAlerts.sendDue();
        assertThat(jdbc.queryForObject("select count(*) from catalog_stock_alert where notified_at is null", Long.class)).isZero();
    }

    @Test
    void categoriesCanHaveASizeGuide() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Dresses", false);
        long brand = taxonomy("brands", "Acme", false);
        long dress = product("Wrap Dress", brand, dept, cat, "40.00", 3, true);
        mvc.perform(get("/products/" + dress)).andExpect(jsonPath("$.sizeGuide").doesNotExist());

        as(admin, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Size, Bust (in), Waist (in)\\nS, 33-34, 26-27\\n\\nM, 35-36\\n\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sizeGuide.columns", contains("Size", "Bust (in)", "Waist (in)")))
                .andExpect(jsonPath("$.sizeGuide.rows[1]", contains("M", "35-36", "")));
        mvc.perform(get("/products/" + dress))
                .andExpect(jsonPath("$.sizeGuide.columns[1]").value("Bust (in)"))
                .andExpect(jsonPath("$.sizeGuide.rows", hasSize(2)));
        // pasted from a spreadsheet: tabs, and commas inside values are kept
        as(admin, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Size\\tFits\\nS\\t4, 6\"}"))
                .andExpect(jsonPath("$.sizeGuide.rows[0]", contains("S", "4, 6")));
        as(admin, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Size, Bust\\nS, 33, 26\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.text").value("Row 2 has more values than there are headings."));
        as(admin, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Size\\nS\"}"))
                .andExpect(status().isBadRequest());
        as(user, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"\"}"))
                .andExpect(status().isForbidden());
        as(admin, put("/admin/categories/" + cat + "/size-guide").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" \"}"))
                .andExpect(jsonPath("$.sizeGuide").doesNotExist());
        mvc.perform(get("/products/" + dress)).andExpect(jsonPath("$.sizeGuide").doesNotExist());
    }

    private ResultActions reserve(String orderRef, String items) throws Exception {
        return mvc.perform(post("/internal/stock/reserve").header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content("{\"orderRef\":\"" + orderRef + "\",\"items\":" + items + "}"));
    }

    private void release(String orderRef) throws Exception {
        mvc.perform(post("/internal/stock/release").header("X-Internal-Api-Key", "internal-test-key")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"orderRef\":\"" + orderRef + "\"}"))
                .andExpect(jsonPath("$.status").value("RELEASED"));
    }

    @Test
    void sizesAndColoursAreSavedTidiedAndFiltered() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);

        // stock comes from the variants; spelling is tidied so filters group them
        long tee = create("/admin/products", productJson("Cotton Tee", brand, dept, cat, """
                [{"color":"black","size":" m ","stock":2},{"color":"BLACK","size":"l","stock":0},
                 {"color":"navy  blue","size":"s","stock":3}]"""));
        as(admin, get("/admin/products/" + tee))
                .andExpect(jsonPath("$.stock").value(5))
                .andExpect(jsonPath("$.variants[*].color").value(contains("Black", "Black", "Navy blue")))
                .andExpect(jsonPath("$.variants[*].size").value(contains("M", "L", "S")));
        mvc.perform(get("/products/" + tee))
                .andExpect(jsonPath("$.stock").value(5))
                .andExpect(jsonPath("$.variants.length()").value(3))
                .andExpect(jsonPath("$.variants[1].inStock").value(false));
        long jeans = create("/admin/products", productJson("Straight Jeans", brand, dept, cat, """
                [{"size":"32","stock":1},{"size":"28","stock":4},{"size":"XS","stock":1}]"""));
        product("Plain Scarf", brand, dept, cat, "12.00", 6, true);

        // sizes in size order, only those in stock; colours by how many products have them
        mvc.perform(get("/filters"))
                .andExpect(jsonPath("$.sizes[*].id").value(contains("XS", "S", "M", "28", "32")))
                .andExpect(jsonPath("$.colors[*].id").value(contains("Black", "Navy blue")));
        mvc.perform(get("/products").param("sizes", "m")).andExpect(jsonPath("$.items[*].id").value(contains((int) tee)));
        mvc.perform(get("/products").param("sizes", "L")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/products").param("sizes", "xs,s")).andExpect(jsonPath("$.total").value(2));
        // black AND size S: the tee has black and has S, but not black in S
        mvc.perform(get("/products").param("colors", "black").param("sizes", "s"))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/filters").param("colors", "black"))
                .andExpect(jsonPath("$.sizes[*].id").value(contains("M")));
        mvc.perform(get("/products/lookup").param("ids", String.valueOf(jeans)))
                .andExpect(jsonPath("$[0].variants[*].size").value(contains("32", "28", "XS")));

        // listed twice (ignoring case), or a row missing what the others have
        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(productJson("Dup", brand, dept,
                cat, "[{\"color\":\"Red\",\"size\":\"M\",\"stock\":1},{\"color\":\"red\",\"size\":\"m\",\"stock\":1}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.variants").value("This colour and size is listed twice"));
        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(productJson("Half", brand, dept,
                cat, "[{\"color\":\"Red\",\"size\":\"M\",\"stock\":1},{\"size\":\"L\",\"stock\":1}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.variants").value("Enter a colour, as the other rows have one"));
        as(admin, post("/admin/products").contentType(MediaType.APPLICATION_JSON).content(productJson("Empty", brand, dept,
                cat, "[{\"color\":\" \",\"stock\":1}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.variants").value("Enter a colour, a size or both"));
        as(admin, get("/admin/products")).andExpect(jsonPath("$.total").value(3));
    }

    private ResultActions restock(String returnRef, String orderRef, String items) throws Exception {
        return mvc.perform(post("/internal/stock/restock").header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"returnRef\":\"%s\",\"orderRef\":\"%s\",\"items\":%s}".formatted(returnRef, orderRef, items)));
    }

    @Test
    void returnedItemsGoBackInStockOnceAndNeverMoreThanTheOrderTook() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        long tee = create("/admin/products", productJson("Cotton Tee", brand, dept, cat, """
                [{"color":"Black","size":"M","stock":3},{"color":"Black","size":"L","stock":2}]"""));
        long scarf = product("Plain Scarf", brand, dept, cat, "12.00", 5, true);
        String body = as(admin, get("/admin/products/" + tee)).andReturn().getResponse().getContentAsString();
        int m = JsonPath.read(body, "$.variants[0].id");

        reserve("order-7", "[{\"productId\":%d,\"variantId\":%d,\"quantity\":2},{\"productId\":%d,\"quantity\":3}]"
                .formatted(tee, m, scarf)).andExpect(status().isOk());
        String oneM = "[{\"productId\":%d,\"variantId\":%d,\"quantity\":1}]".formatted(tee, m);

        // no stock was taken for an unknown order; more than the order took is refused, and changes nothing
        restock("return-1", "order-unknown", oneM).andExpect(status().isConflict());
        restock("return-1", "order-7", "[{\"productId\":%d,\"quantity\":4}]".formatted(scarf))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['" + scarf + "']").value("Returning 4, but only 3 can still come back"));

        for (int i = 0; i < 2; i++) { // a retry adds nothing twice
            restock("return-1", "order-7", oneM).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESTOCKED"));
        }
        mvc.perform(get("/products/" + tee))
                .andExpect(jsonPath("$.stock").value(4))
                .andExpect(jsonPath("$.variants[0].stock").value(2));
        as(admin, get("/admin/products/" + tee)).andExpect(jsonPath("$.soldCount").value(1));

        // the second M is all that is left of that line
        restock("return-2", "order-7", "[{\"productId\":%d,\"variantId\":%d,\"quantity\":2}]".formatted(tee, m))
                .andExpect(status().isConflict());

        // cancelling the order later gives back only what was not returned already
        release("order-7");
        mvc.perform(get("/products/" + tee))
                .andExpect(jsonPath("$.stock").value(5))
                .andExpect(jsonPath("$.variants[0].stock").value(3));
        mvc.perform(get("/products/" + scarf)).andExpect(jsonPath("$.stock").value(5));
        as(admin, get("/admin/products/" + tee)).andExpect(jsonPath("$.soldCount").value(0));

        // after the release there is nothing left to restock
        restock("return-3", "order-7", oneM).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ALREADY_RELEASED"));
        mvc.perform(get("/products/" + tee)).andExpect(jsonPath("$.stock").value(5));
    }

    @Test
    void stockIsTakenFromTheChosenSizeAndColour() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Tops", false);
        long brand = taxonomy("brands", "Acme", false);
        long tee = create("/admin/products", productJson("Cotton Tee", brand, dept, cat, """
                [{"color":"Black","size":"M","stock":2},{"color":"Black","size":"L","stock":1}]"""));
        long scarf = product("Plain Scarf", brand, dept, cat, "12.00", 6, true);
        String body = as(admin, get("/admin/products/" + tee)).andReturn().getResponse().getContentAsString();
        int m = JsonPath.read(body, "$.variants[0].id");
        int l = JsonPath.read(body, "$.variants[1].id");

        // a product with sizes needs one chosen; a variant of another product is not found
        reserve("order-x", "[{\"productId\":%d,\"quantity\":1}]".formatted(tee))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['" + tee + "']").value("Choose a colour or size"));
        reserve("order-y", "[{\"productId\":%d,\"variantId\":%d,\"quantity\":1}]".formatted(scarf, m))
                .andExpect(status().isConflict());

        String order = "[{\"productId\":%d,\"variantId\":%d,\"quantity\":1},{\"productId\":%d,\"variantId\":%d,\"quantity\":1},{\"productId\":%d,\"quantity\":2}]"
                .formatted(tee, m, tee, m, scarf);
        for (int i = 0; i < 2; i++) { // duplicate lines merge, and a retry takes nothing twice
            reserve("order-1", order).andExpect(status().isOk());
        }
        mvc.perform(get("/products/" + tee))
                .andExpect(jsonPath("$.stock").value(1))
                .andExpect(jsonPath("$.variants[0].stock").value(0))
                .andExpect(jsonPath("$.variants[1].stock").value(1));

        // all or nothing: M is sold out, so L and the scarf keep their stock
        reserve("order-2", "[{\"productId\":%d,\"variantId\":%d,\"quantity\":1},{\"productId\":%d,\"variantId\":%d,\"quantity\":1},{\"productId\":%d,\"quantity\":1}]"
                .formatted(tee, l, tee, m, scarf))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['" + tee + ":" + m + "']").value("Requested 1, available 0"));
        mvc.perform(get("/products/lookup").param("ids", tee + "," + scarf))
                .andExpect(jsonPath("$[?(@.id==" + tee + ")].stock").value(contains(1)))
                .andExpect(jsonPath("$[?(@.id==" + scarf + ")].stock").value(contains(4)));

        // editing keeps the variant (matched by id) and its sales; restocking M
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(productJson("Cotton Tee",
                brand, dept, cat, "[{\"id\":%d,\"color\":\"Black\",\"size\":\"M\",\"stock\":5},{\"id\":%d,\"color\":\"Black\",\"size\":\"L\",\"stock\":1}]"
                        .formatted(m, l))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(6))
                .andExpect(jsonPath("$.variants[0].id").value(m))
                .andExpect(jsonPath("$.variants[0].soldCount").value(2));

        release("order-1");
        release("order-1");
        mvc.perform(get("/products/" + tee))
                .andExpect(jsonPath("$.stock").value(8))
                .andExpect(jsonPath("$.variants[0].stock").value(7));
        as(admin, get("/admin/products/" + tee)).andExpect(jsonPath("$.soldCount").value(0));

        // a size removed while an order holds it: the sale is taken back, but no stock reappears
        reserve("order-3", "[{\"productId\":%d,\"variantId\":%d,\"quantity\":1}]".formatted(tee, l))
                .andExpect(status().isOk());
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content(productJson("Cotton Tee",
                brand, dept, cat, "[{\"id\":%d,\"color\":\"Black\",\"size\":\"M\",\"stock\":7}]".formatted(m))))
                .andExpect(jsonPath("$.stock").value(7));
        release("order-3");
        as(admin, get("/admin/products/" + tee))
                .andExpect(jsonPath("$.stock").value(7))
                .andExpect(jsonPath("$.soldCount").value(0));

        // back to a single item: variants go and the stock field is used
        as(admin, put("/admin/products/" + tee).contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Cotton Tee","description":"Real product","brandId":%d,"departmentId":%d,"categoryId":%d,
                 "price":"30.00","stock":4,"images":["https://cdn.example.com/t.jpg"],"active":true}
                """.formatted(brand, dept, cat)))
                .andExpect(jsonPath("$.stock").value(4))
                .andExpect(jsonPath("$.variants").isEmpty());
        reserve("order-4", "[{\"productId\":%d,\"quantity\":1}]".formatted(tee)).andExpect(status().isOk());
    }

    @Test
    void reviewServiceKeepsRatingsUpToDate() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Dresses", false);
        long brand = taxonomy("brands", "Acme", false);
        long dress = product("Linen Wrap Dress", brand, dept, cat, "39.99", 3, true);
        product("Pleated Skirt", brand, dept, cat, "25.00", 3, true);
        String rating = "/internal/products/" + dress + "/rating";

        mvc.perform(put(rating).contentType(MediaType.APPLICATION_JSON).content("{\"average\":3.5,\"count\":2}"))
                .andExpect(status().isUnauthorized());
        as(admin, put(rating).contentType(MediaType.APPLICATION_JSON).content("{\"average\":3.5,\"count\":2}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(rating).header("X-Internal-Api-Key", "internal-test-key").contentType(MediaType.APPLICATION_JSON)
                .content("{\"average\":6,\"count\":2}")).andExpect(status().isBadRequest());
        mvc.perform(put(rating).header("X-Internal-Api-Key", "internal-test-key").contentType(MediaType.APPLICATION_JSON)
                .content("{\"average\":3.5,\"count\":2}")).andExpect(status().isNoContent());
        // a product deleted in the meantime is not an error
        mvc.perform(put("/internal/products/999999/rating").header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content("{\"average\":4,\"count\":1}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/products/" + dress))
                .andExpect(jsonPath("$.rating").value(3.5)).andExpect(jsonPath("$.reviewCount").value(2));
        mvc.perform(get("/products").param("sort", "top_rated"))
                .andExpect(jsonPath("$.items[0].id").value(dress))
                .andExpect(jsonPath("$.items[0].reviewCount").value(2))
                .andExpect(jsonPath("$.items[1].rating").value(nullValue()));
        mvc.perform(get("/products/lookup").param("ids", String.valueOf(dress)))
                .andExpect(jsonPath("$[0].rating").value(3.5)).andExpect(jsonPath("$[0].reviewCount").value(2));

        // the last review was removed
        mvc.perform(put(rating).header("X-Internal-Api-Key", "internal-test-key").contentType(MediaType.APPLICATION_JSON)
                .content("{\"average\":null,\"count\":0}")).andExpect(status().isNoContent());
        mvc.perform(get("/products/" + dress))
                .andExpect(jsonPath("$.rating").value(nullValue())).andExpect(jsonPath("$.reviewCount").value(0));
    }

    @Test
    void deletedProductsAreClearedFromReviewsAndSavedItems() throws Exception {
        long dept = taxonomy("departments", "Women", false);
        long cat = taxonomy("categories", "Dresses", false);
        long brand = taxonomy("brands", "Acme", false);
        long dress = product("Linen Wrap Dress", brand, dept, cat, "39.99", 3, true);
        // review-service is restarting; wishlist-service answers
        when(events.clearReviews(dress)).thenReturn(false);
        when(events.clearSavedItems(dress)).thenReturn(true);

        as(admin, delete("/admin/products/" + dress)).andExpect(status().isNoContent());
        verify(events).clearReviews(dress);
        verify(events).clearSavedItems(dress);
        var pending = pendingDeletions.findById(dress).orElseThrow();
        assertThat(pending.isSavedItemsCleared()).isTrue();
        assertThat(pending.isReviewsCleared()).isFalse();

        // the retry only asks the service that has not answered yet
        when(events.clearReviews(dress)).thenReturn(true);
        deletions.sendPending();
        verify(events, times(2)).clearReviews(dress);
        verify(events, times(1)).clearSavedItems(dress);
        assertThat(pendingDeletions.count()).isZero();
    }
}
