package com.example.commerceflow.notification;

import com.example.commerceflow.messaging.MessagingTopology;
import com.example.commerceflow.messaging.OrderPaidMessage;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderPaidNotificationConsumer {
    private final NotificationRepository notifications;
    private final JsonMapper json;

    public OrderPaidNotificationConsumer(NotificationRepository notifications, JsonMapper json) {
        this.notifications = notifications;
        this.json = json;
    }

    @RabbitListener(queues = MessagingTopology.ORDER_PAID_QUEUE)
    @Transactional
    public void onOrderPaid(String payload) {
        try {
            OrderPaidMessage message = json.readValue(payload, OrderPaidMessage.class);
            notifications.insertIfAbsent(
                    message.eventId(),
                    message.userId(),
                    "ORDER_PAID",
                    "订单 " + message.orderNo() + " 已支付，金额 ¥" + message.amount());
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("无法解析 ORDER_PAID 消息", exception);
        }
    }
}
