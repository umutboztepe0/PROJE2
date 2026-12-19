package com.shop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.dto.CartItemRequest;
import com.shop.dto.ProductRequest;
import com.shop.dto.ProductResponse;
import com.shop.entity.Role;
import com.shop.entity.User;
import com.shop.exception.InsufficientStockException;
import com.shop.repository.ProductRepository;
import com.shop.repository.UserRepository;
import com.shop.service.CartService;
import com.shop.service.OrderService;
import com.shop.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end verification against a real PostgreSQL and a real Redis (needs Docker; run with `mvn verify`):
 * Flyway migrations, JPA schema validation, JWT security, Redis cart, product cache eviction,
 * checkout stock locking, payments, and a concurrency test proving stock is never oversold.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ShopFlowIT {

    // Test-only secret (53 bytes, Base64).
    private static final String TEST_JWT_SECRET =
            "dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLTEyMzQ1Njc4OTA=";
    private static final String ADMIN_PASSWORD = "Adm1nStrongPass!";
    private static final String USER_PASSWORD = "S3curePass123";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", "testredispass");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "testredispass");
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 20);
        registry.add("app.jwt.secret", () -> TEST_JWT_SECRET);
        registry.add("app.admin.username", () -> "rootadmin");
        registry.add("app.admin.email", () -> "rootadmin@example.com");
        registry.add("app.admin.password", () -> ADMIN_PASSWORD);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrderService orderService;
    @Autowired
    private CartService cartService;
    @Autowired
    private ProductService productService;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    // ------------------------------------------------------------------ helpers

    private static String unique() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + body(result).get("accessToken").asText();
    }

    /** Registers a new customer and returns the Authorization header value. */
    private String registerAndLogin(String username) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "username", username,
                                "email", username + "@example.com",
                                "password", USER_PASSWORD,
                                "fullName", "Test Customer"))))
                .andExpect(status().isCreated());
        return login(username, USER_PASSWORD);
    }

    private long createProduct(String adminAuth, String name, String price, int stock) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", name,
                                "description", "integration test product",
                                "price", new BigDecimal(price),
                                "stockQuantity", stock))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private void addToCart(String auth, long productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productId", productId, "quantity", quantity))))
                .andExpect(status().isCreated());
    }

    private long checkout(String auth) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders").header("Authorization", auth))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private String card(String number) throws Exception {
        return json(Map.of(
                "cardNumber", number,
                "cardHolder", "Test Customer",
                "expiryMonth", 12,
                "expiryYear", 2035,
                "cvv", "123"));
    }

    // ------------------------------------------------------------------ tests

    @Test
    @DisplayName("full flow: catalog -> cart -> checkout -> failed payment -> successful payment -> shipping")
    void fullPurchaseFlow() throws Exception {
        String adminAuth = login("rootadmin", ADMIN_PASSWORD);
        String suffix = unique();
        long productId = createProduct(adminAuth, "Keyboard " + suffix, "89.90", 10);

        String auth = registerAndLogin("shopper" + suffix);

        // public catalog read (also warms the Redis cache)
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(10));

        // cart lives in Redis
        addToCart(auth, productId, 2);
        mockMvc.perform(get("/api/v1/cart").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalAmount").value(179.8));

        // checkout reserves stock and empties the cart
        long orderId = checkout(auth);
        mockMvc.perform(get("/api/v1/orders/" + orderId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(179.8));
        mockMvc.perform(get("/api/v1/cart").header("Authorization", auth))
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(0));

        // cached product page must reflect the new stock (cache eviction after commit)
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(jsonPath("$.stockQuantity").value(8));

        // declined card: 402, order stays payable
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payments")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(card("4000000000000002")))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value("DECLINED"));
        mockMvc.perform(get("/api/v1/orders/" + orderId).header("Authorization", auth))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        // approved card: 201 and order becomes PAID
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payments")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(card("4242424242424242")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.cardLast4").value("4242"));
        mockMvc.perform(get("/api/v1/orders/" + orderId).header("Authorization", auth))
                .andExpect(jsonPath("$.status").value("PAID"));

        // double payment is rejected
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payments")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(card("4242424242424242")))
                .andExpect(status().isConflict());

        // both attempts are recorded
        mockMvc.perform(get("/api/v1/orders/" + orderId + "/payments").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // another customer cannot see or pay this order
        String other = registerAndLogin("other" + suffix);
        mockMvc.perform(get("/api/v1/orders/" + orderId).header("Authorization", other))
                .andExpect(status().isNotFound());

        // customers cannot use the admin area, the admin can ship the order
        mockMvc.perform(put("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));
    }

    @Test
    @DisplayName("cancelling an unpaid order returns the stock; a cancelled order cannot be paid")
    void cancelRestoresStock() throws Exception {
        String adminAuth = login("rootadmin", ADMIN_PASSWORD);
        String suffix = unique();
        long productId = createProduct(adminAuth, "Mouse " + suffix, "25.00", 5);
        String auth = registerAndLogin("canceller" + suffix);

        addToCart(auth, productId, 3);
        long orderId = checkout(auth);
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(jsonPath("$.stockQuantity").value(2));

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(jsonPath("$.stockQuantity").value(5));

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payments")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(card("4242424242424242")))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("admin product changes are visible immediately despite the Redis cache; deleted products vanish")
    void cacheEvictionOnAdminChanges() throws Exception {
        String adminAuth = login("rootadmin", ADMIN_PASSWORD);
        String suffix = unique();
        long productId = createProduct(adminAuth, "Monitor " + suffix, "199.00", 3);

        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(jsonPath("$.price").value(199.0));

        mockMvc.perform(put("/api/v1/products/" + productId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "Monitor v2 " + suffix,
                                "description", "updated",
                                "price", new BigDecimal("179.00"),
                                "stockQuantity", 3))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(jsonPath("$.price").value(179.0))
                .andExpect(jsonPath("$.name").value("Monitor v2 " + suffix));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/products/" + productId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("checkout with insufficient stock fails with 409 and leaves stock and cart untouched")
    void checkoutInsufficientStockRollsBack() throws Exception {
        String adminAuth = login("rootadmin", ADMIN_PASSWORD);
        String suffix = unique();
        long productId = createProduct(adminAuth, "Rare " + suffix, "50.00", 2);
        String auth = registerAndLogin("greedy" + suffix);
        addToCart(auth, productId, 2);

        // someone else (admin lowers the stock) before checkout
        mockMvc.perform(put("/api/v1/products/" + productId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "Rare " + suffix,
                                "price", new BigDecimal("50.00"),
                                "stockQuantity", 1))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders").header("Authorization", auth))
                .andExpect(status().isConflict());

        assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(1);
        mockMvc.perform(get("/api/v1/cart").header("Authorization", auth))
                .andExpect(jsonPath("$.totalItems").value(2));
    }

    @Test
    @DisplayName("10 concurrent checkouts for 5 units: exactly 5 succeed and stock ends at 0")
    void concurrentCheckoutsNeverOversell() throws Exception {
        String suffix = unique();
        ProductResponse product = productService.create(
                new ProductRequest("Limited " + suffix, "only 5 exist", new BigDecimal("10.00"), 5));

        int buyers = 10;
        List<Long> userIds = new ArrayList<>();
        for (int i = 0; i < buyers; i++) {
            String username = "racer" + i + suffix;
            User saved = userRepository.save(new User(username, username + "@example.com",
                    passwordEncoder.encode(USER_PASSWORD), "Racer " + i, Role.USER));
            userIds.add(saved.getId());
            cartService.addItem(saved.getId(), new CartItemRequest(product.id(), 1));
        }

        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch ready = new CountDownLatch(buyers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (Long buyerId : userIds) {
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    orderService.checkout(buyerId);
                    return true;
                } catch (InsufficientStockException expected) {
                    return false;
                }
            }));
        }
        ready.await();
        start.countDown();

        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get(60, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(5);
        assertThat(productRepository.findById(product.id()).orElseThrow().getStockQuantity()).isZero();
    }

    @Test
    @DisplayName("unauthenticated users can browse but not use cart or orders")
    void securityBoundaries() throws Exception {
        mockMvc.perform(get("/api/v1/products")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/cart")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
