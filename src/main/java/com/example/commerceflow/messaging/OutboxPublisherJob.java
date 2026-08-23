package com.example.commerceflow.messaging;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class OutboxPublisherJob {
    private final OutboxEventRepository events;
    private final RabbitTemplate rabbit;

    public OutboxPublisherJob(OutboxEventRepository events, RabbitTemplate rabbit) {
        this.events = events;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelayString = "${commerceflow.messaging.outbox-publish-delay}")
    @Transactional
    public int publishPending() {
        var pending = events.lockPending();
        pending.forEach(event -> {
            publishAndConfirm(event);
            event.markPublished();
        });
        return pending.size();
    }

    private void publishAndConfirm(OutboxEvent event) {
        var correlation = new CorrelationData(event.getId().toString());
        rabbit.convertAndSend(
                MessagingTopology.ORDER_EXCHANGE,
                MessagingTopology.ORDER_PAID_ROUTING_KEY,
                event.getPayload(),
                correlation);
        try {
            var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
            if (!confirm.ack() || correlation.getReturned() != null) {
                throw new AmqpException("RabbitMQ did not route outbox event " + event.getId());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrupted while confirming outbox event " + event.getId(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new AmqpException("Could not confirm outbox event " + event.getId(), e);
        }
    }
}
