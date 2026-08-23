package com.example.commerceflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerceflow.common.ApiException;
import com.example.commerceflow.inventory.InventoryRepository;
import com.example.commerceflow.order.OrderService;
import com.example.commerceflow.order.OrderView;
import com.example.commerceflow.payment.PaymentEventRepository;
import com.example.commerceflow.payment.PaymentResult;
import com.example.commerceflow.payment.PaymentService;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PaymentIdempotencyIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("commerceflow.order.timeout-scan-delay", () -> "1h");
    }

    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired PaymentEventRepository events;
    @Autowired InventoryRepository inventory;
    @Autowired MockMvc mvc;
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void eventIdIsBoundToItsOriginalPayloadEvenUnderConcurrency() throws Exception {
        OrderView first = order("payment-hardening-order-1");
        OrderView second = order("payment-hardening-order-2");

        OrderView replay = payments.handle("payment-hardening-event-1", first.id(), first.totalAmount(), PaymentResult.SUCCESS);
        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(payments.handle("payment-hardening-event-1", first.id(), first.totalAmount(), PaymentResult.SUCCESS).id())
                .isEqualTo(first.id());
        assertThatThrownBy(() -> payments.handle(
                        "payment-hardening-event-1", second.id(), second.totalAmount(), PaymentResult.SUCCESS))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.code()).isEqualTo("PAYMENT_EVENT_CONFLICT"));
        assertThatThrownBy(() -> payments.handle(
                        "payment-hardening-event-1", first.id(), first.totalAmount().add(new BigDecimal("0.01")),
                        PaymentResult.SUCCESS))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.code()).isEqualTo("PAYMENT_EVENT_CONFLICT"));
        assertThatThrownBy(() -> payments.handle(
                        "payment-hardening-event-1", first.id(), first.totalAmount(), PaymentResult.FAILED))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.code()).isEqualTo("PAYMENT_EVENT_CONFLICT"));

        OrderView rollbackOrder = order("payment-hardening-rollback-order");
        new TransactionTemplate(transactionManager).executeWithoutResult(ignored ->
                orders.locked(rollbackOrder.id()).markPaid());
        int totalBeforeRollback = inventory.findById(1L).orElseThrow().getTotalQuantity();
        int reservedBeforeRollback = inventory.findById(1L).orElseThrow().getReservedQuantity();
        assertThatThrownBy(() -> payments.handle(
                        "payment-hardening-event-rollback", rollbackOrder.id(), rollbackOrder.totalAmount(),
                        PaymentResult.SUCCESS))
                .isInstanceOf(ApiException.class);
        assertThat(events.countByGatewayEventId("payment-hardening-event-rollback")).isZero();
        assertThat(inventory.findById(1L).orElseThrow().getTotalQuantity()).isEqualTo(totalBeforeRollback);
        assertThat(inventory.findById(1L).orElseThrow().getReservedQuantity()).isEqualTo(reservedBeforeRollback);

        OrderView third = order("payment-hardening-order-3");
        OrderView fourth = order("payment-hardening-order-4");
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> invokeAfter(start, third, "payment-hardening-event-2"));
            var two = executor.submit(() -> invokeAfter(start, fourth, "payment-hardening-event-2"));
            start.countDown();

            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder("SUCCESS", "PAYMENT_EVENT_CONFLICT");
        }
        assertThat(events.countByGatewayEventId("payment-hardening-event-1")).isOne();
        assertThat(events.countByGatewayEventId("payment-hardening-event-2")).isOne();
    }

    @Test
    void callbackWaitsForTheDatabaseTransactionLock() throws Exception {
        OrderView order = order("payment-hardening-lock-order");
        String eventId = "payment-hardening-lock-event";

        try (Connection blocker = dataSource.getConnection();
                PreparedStatement lock = blocker.prepareStatement(
                        "select pg_advisory_xact_lock(hashtextextended(?, 0))")) {
            blocker.setAutoCommit(false);
            lock.setString(1, eventId);
            lock.execute();

            var executor = Executors.newSingleThreadExecutor();
            var callback = executor.submit(() ->
                    payments.handle(eventId, order.id(), order.totalAmount(), PaymentResult.SUCCESS));
            boolean released = false;
            try {
                assertThat(waitForAdvisoryWaiter(Duration.ofSeconds(5))).isTrue();
                assertThat(callback).isNotDone();
                blocker.commit();
                released = true;
                assertThat(callback.get(5, TimeUnit.SECONDS).id()).isEqualTo(order.id());
            } finally {
                if (!released) blocker.rollback();
                executor.shutdownNow();
            }
        }
        assertThat(events.countByGatewayEventId(eventId)).isOne();
    }

    @Test
    void oversizedEventIdIsRejectedAtTheApiBoundary() throws Exception {
        mvc.perform(post("/api/payments/simulated/callback")
                        .header("X-Simulated-Payment-Secret", "local-simulated-payment-only")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayEventId\":\"" + "x".repeat(101)
                                + "\",\"orderId\":\"00000000-0000-0000-0000-000000000001\","
                                + "\"amount\":1,\"result\":\"SUCCESS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.gatewayEventId").exists());
    }

    private OrderView order(String idempotencyKey) {
        return orders.create("demo@example.com", idempotencyKey, List.of(new OrderService.OrderLineRequest(1L, 1)));
    }

    private String invokeAfter(CountDownLatch start, OrderView order, String eventId) throws InterruptedException {
        start.await();
        try {
            payments.handle(eventId, order.id(), order.totalAmount(), PaymentResult.SUCCESS);
            return "SUCCESS";
        } catch (ApiException error) {
            return error.code();
        }
    }

    private boolean waitForAdvisoryWaiter(Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            Boolean waiting = jdbc.queryForObject(
                    "select exists(select 1 from pg_locks where locktype = 'advisory' and not granted)", Boolean.class);
            if (Boolean.TRUE.equals(waiting)) return true;
            Thread.sleep(20);
        }
        return false;
    }
}
