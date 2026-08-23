package com.example.commerceflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerceflow.common.ConflictException;
import com.example.commerceflow.messaging.OutboxEventRepository;
import com.example.commerceflow.messaging.OutboxPublisherJob;
import com.example.commerceflow.messaging.MessagingTopology;
import com.example.commerceflow.notification.NotificationRepository;
import com.example.commerceflow.notification.OrderPaidNotificationConsumer;
import com.example.commerceflow.order.OrderService;
import com.example.commerceflow.order.OrderView;
import com.example.commerceflow.payment.PaymentResult;
import com.example.commerceflow.payment.PaymentService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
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
class MessagingFlowIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);
    @Container static final GenericContainer<?> RABBIT = new GenericContainer<>(
                    DockerImageName.parse("rabbitmq:4.3.4-management-alpine"))
            .withEnv("RABBITMQ_DEFAULT_USER", "commerceflow_test")
            .withEnv("RABBITMQ_DEFAULT_PASS", "commerceflow_test")
            .withExposedPorts(5672);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.rabbitmq.host", RABBIT::getHost);
        properties.add("spring.rabbitmq.port", () -> RABBIT.getMappedPort(5672));
        properties.add("spring.rabbitmq.username", () -> "commerceflow_test");
        properties.add("spring.rabbitmq.password", () -> "commerceflow_test");
        properties.add("spring.rabbitmq.listener.simple.auto-startup", () -> "true");
        properties.add("commerceflow.order.timeout-scan-delay", () -> "1h");
        properties.add("commerceflow.messaging.outbox-publish-delay", () -> "1h");
    }

    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired OutboxEventRepository outbox;
    @Autowired OutboxPublisherJob publisher;
    @Autowired NotificationRepository notifications;
    @Autowired OrderPaidNotificationConsumer consumer;
    @Autowired RabbitTemplate rabbit;
    @Autowired MockMvc mvc;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void paidOrderFlowsThroughOutboxRabbitAndIdempotentNotification() throws Exception {
        OrderView paid = order("messaging-paid-order");
        payments.handle("messaging-payment-event", paid.id(), paid.totalAmount(), PaymentResult.SUCCESS);

        var event = outbox.findByAggregateId(paid.id()).orElseThrow();
        assertThat(event.getPublishedAt()).isNull();
        assertThat(publisher.publishPending()).isEqualTo(1);
        await(() -> notifications.countByEventId(event.getId()) == 1, Duration.ofSeconds(10));
        assertThat(outbox.findById(event.getId()).orElseThrow().getPublishedAt()).isNotNull();

        consumer.onOrderPaid(event.getPayload());
        consumer.onOrderPaid(event.getPayload());
        assertThat(notifications.countByEventId(event.getId())).isOne();

        String token = login();
        mvc.perform(get("/api/notifications?size=10").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("ORDER_PAID"));
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());

        OrderView rejected = order("messaging-rejected-order");
        assertThatThrownBy(() -> payments.handle(
                        "messaging-rejected-payment", rejected.id(), rejected.totalAmount().add(BigDecimal.ONE),
                        PaymentResult.SUCCESS))
                .isInstanceOf(ConflictException.class);
        assertThat(outbox.countByAggregateId(rejected.id())).isZero();

        OrderView unroutable = order("messaging-unroutable-order");
        payments.handle("messaging-unroutable-payment", unroutable.id(), unroutable.totalAmount(), PaymentResult.SUCCESS);
        var unroutableEvent = outbox.findByAggregateId(unroutable.id()).orElseThrow();
        rabbit.execute(channel -> {
            channel.queueUnbind(
                    MessagingTopology.ORDER_PAID_QUEUE,
                    MessagingTopology.ORDER_EXCHANGE,
                    MessagingTopology.ORDER_PAID_ROUTING_KEY,
                    Map.of());
            return null;
        });
        try {
            assertThatThrownBy(publisher::publishPending).isInstanceOf(AmqpException.class);
            assertThat(outbox.findById(unroutableEvent.getId()).orElseThrow().getPublishedAt()).isNull();
        } finally {
            rabbit.execute(channel -> {
                channel.queueBind(
                        MessagingTopology.ORDER_PAID_QUEUE,
                        MessagingTopology.ORDER_EXCHANGE,
                        MessagingTopology.ORDER_PAID_ROUTING_KEY,
                        Map.of());
                return null;
            });
        }
        assertThat(publisher.publishPending()).isEqualTo(1);
        await(() -> notifications.countByEventId(unroutableEvent.getId()) == 1, Duration.ofSeconds(10));

        OrderView brokerOffline = order("messaging-broker-offline-order");
        payments.handle(
                "messaging-broker-offline-payment",
                brokerOffline.id(),
                brokerOffline.totalAmount(),
                PaymentResult.SUCCESS);
        var retained = outbox.findByAggregateId(brokerOffline.id()).orElseThrow();
        RABBIT.stop();
        assertThatThrownBy(publisher::publishPending).isInstanceOf(AmqpException.class);
        assertThat(outbox.findById(retained.getId()).orElseThrow().getPublishedAt()).isNull();
    }

    private OrderView order(String idempotencyKey) {
        return orders.create("demo@example.com", idempotencyKey, List.of(new OrderService.OrderLineRequest(1L, 1)));
    }

    private String login() throws Exception {
        JsonNode response = json.readTree(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.com\",\"password\":\"demo123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        return response.get("accessToken").asText();
    }

    private void await(Check check, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (check.done()) return;
            Thread.sleep(50);
        }
        throw new AssertionError("condition was not met within " + timeout);
    }

    @FunctionalInterface
    private interface Check {
        boolean done() throws Exception;
    }
}
