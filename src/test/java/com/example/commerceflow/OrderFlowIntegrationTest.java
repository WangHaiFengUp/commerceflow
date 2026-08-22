package com.example.commerceflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerceflow.inventory.InventoryRepository;
import com.example.commerceflow.payment.PaymentEventRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class OrderFlowIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("commerceflow.order.timeout-scan-delay", () -> "1h");
    }

    @Autowired MockMvc mvc;
    @Autowired InventoryRepository inventory;
    @Autowired PaymentEventRepository payments;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void completeOrderLifecycleIsIdempotentAndAudited() throws Exception {
        String customer = login("demo@example.com", "demo123");
        String admin = login("admin@example.com", "admin123");

        JsonNode catalog = body(mvc.perform(get("/api/products?page=0&size=2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(2)).andReturn());
        long productId = catalog.get("content").get(0).get("id").asLong();
        int totalBefore = inventory.findById(productId).orElseThrow().getTotalQuantity();

        String request = "{\"items\":[{\"productId\":" + productId + ",\"quantity\":2}]}";
        JsonNode created = body(mvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + customer)
                        .header("Idempotency-Key", "demo-order-key-0001")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_PAYMENT")).andReturn());

        String orderId = created.get("id").asText();
        String amount = created.get("totalAmount").asText();
        mvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + customer)
                        .header("Idempotency-Key", "demo-order-key-0001")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(orderId));
        assertThat(inventory.findById(productId).orElseThrow().getReservedQuantity()).isEqualTo(2);

        String callback = "{\"gatewayEventId\":\"pay-event-0001\",\"orderId\":\"" + orderId
                + "\",\"amount\":" + amount + ",\"result\":\"SUCCESS\"}";
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/payments/simulated/callback")
                            .header("X-Simulated-Payment-Secret", "local-simulated-payment-only")
                            .contentType(MediaType.APPLICATION_JSON).content(callback))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        }
        assertThat(payments.count()).isEqualTo(1);
        assertThat(inventory.findById(productId).orElseThrow().getReservedQuantity()).isZero();
        assertThat(inventory.findById(productId).orElseThrow().getTotalQuantity()).isEqualTo(totalBefore - 2);

        mvc.perform(post("/api/admin/orders/{id}/ship", orderId).header("Authorization", "Bearer " + customer))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/orders/{id}/ship", orderId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SHIPPED"));
        mvc.perform(post("/api/orders/{id}/complete", orderId).header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(post("/api/orders/{id}/refund", orderId).header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUND_REQUESTED"));
        mvc.perform(post("/api/admin/orders/{id}/refund/complete", orderId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(get("/api/admin/audits?size=20").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(6));

        REDIS.stop();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/orders")
                            .header("Authorization", "Bearer " + customer)
                            .header("Idempotency-Key", "database-fallback-key-0001")
                            .contentType(MediaType.APPLICATION_JSON).content(request))
                    .andExpect(status().isOk());
        }
        assertThat(inventory.findById(productId).orElseThrow().getReservedQuantity()).isEqualTo(2);
    }

    private String login(String email, String password) throws Exception {
        JsonNode response = body(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn());
        return response.get("accessToken").asText();
    }

    private JsonNode body(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
