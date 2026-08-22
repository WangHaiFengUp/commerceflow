package com.example.commerceflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerceflow.catalog.ProductRepository;
import com.example.commerceflow.inventory.InventoryRepository;
import com.example.commerceflow.order.OrderRepository;
import com.example.commerceflow.order.OrderService;
import com.example.commerceflow.order.OrderStatus;
import com.example.commerceflow.payment.PaymentResult;
import com.example.commerceflow.payment.PaymentService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class OrderTimeoutIntegrationTest {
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

    @Autowired OrderService service;
    @Autowired OrderRepository orders;
    @Autowired ProductRepository products;
    @Autowired InventoryRepository inventory;
    @Autowired JdbcTemplate jdbc;
    @Autowired PaymentService payments;

    @Test
    void expiredOrderIsCancelledAndReservationReleasedOnlyOnce() {
        Long productId = products.findAll().getFirst().getId();
        int reservedBefore = inventory.findById(productId).orElseThrow().getReservedQuantity();
        var order = service.create("demo@example.com", "timeout-order-key-0001",
                List.of(new OrderService.OrderLineRequest(productId, 3)));
        assertThat(inventory.findById(productId).orElseThrow().getReservedQuantity()).isEqualTo(reservedBefore + 3);
        jdbc.update("update orders set expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' where id = ?", order.id());

        assertThat(service.cancelExpired()).isEqualTo(1);
        assertThat(service.cancelExpired()).isZero();
        assertThat(orders.findById(order.id()).orElseThrow().getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(inventory.findById(productId).orElseThrow().getReservedQuantity()).isEqualTo(reservedBefore);

        var paid = service.create("demo@example.com", "paid-timeout-key-0001",
                List.of(new OrderService.OrderLineRequest(productId, 1)));
        payments.handle("paid-timeout-event-0001", paid.id(), paid.totalAmount(), PaymentResult.SUCCESS);
        jdbc.update("update orders set expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' where id = ?", paid.id());
        assertThat(service.cancelExpired()).isZero();
        assertThat(orders.findById(paid.id()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PAID);
    }
}
