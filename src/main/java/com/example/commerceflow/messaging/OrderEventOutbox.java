package com.example.commerceflow.messaging;

import com.example.commerceflow.order.CustomerOrder;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OrderEventOutbox {
    private final OutboxEventRepository events;
    private final JsonMapper json;

    public OrderEventOutbox(OutboxEventRepository events, JsonMapper json) {
        this.events = events;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPaid(CustomerOrder order) {
        UUID eventId = UUID.randomUUID();
        OrderPaidMessage message = new OrderPaidMessage(
                eventId, order.getId(), order.getOrderNo(), order.getUser().getId(), order.getTotalAmount());
        try {
            events.save(new OutboxEvent(eventId, order.getId(), json.writeValueAsString(message)));
        } catch (JacksonException exception) {
            throw new IllegalStateException("订单支付事件序列化失败", exception);
        }
    }
}
