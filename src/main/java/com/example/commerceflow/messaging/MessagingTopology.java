package com.example.commerceflow.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableRabbit
public class MessagingTopology {
    public static final String ORDER_EXCHANGE = "commerceflow.order";
    public static final String ORDER_PAID_QUEUE = "commerceflow.notification.order-paid";
    public static final String ORDER_PAID_ROUTING_KEY = "order.paid";
    public static final String DEAD_LETTER_EXCHANGE = "commerceflow.order.dlx";
    public static final String ORDER_PAID_DEAD_LETTER_QUEUE = "commerceflow.notification.order-paid.dlq";

    @Bean
    DirectExchange orderExchange() {
        return new DirectExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    Queue orderPaidQueue() {
        return QueueBuilder.durable(ORDER_PAID_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(ORDER_PAID_ROUTING_KEY)
                .build();
    }

    @Bean
    Queue orderPaidDeadLetterQueue() {
        return QueueBuilder.durable(ORDER_PAID_DEAD_LETTER_QUEUE).build();
    }

    @Bean
    Binding orderPaidBinding(DirectExchange orderExchange, Queue orderPaidQueue) {
        return BindingBuilder.bind(orderPaidQueue).to(orderExchange).with(ORDER_PAID_ROUTING_KEY);
    }

    @Bean
    Binding orderPaidDeadLetterBinding(DirectExchange deadLetterExchange, Queue orderPaidDeadLetterQueue) {
        return BindingBuilder.bind(orderPaidDeadLetterQueue)
                .to(deadLetterExchange)
                .with(ORDER_PAID_ROUTING_KEY);
    }
}
