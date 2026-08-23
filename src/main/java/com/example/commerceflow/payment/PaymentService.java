package com.example.commerceflow.payment;

import com.example.commerceflow.audit.AuditService;
import com.example.commerceflow.common.ApiException;
import com.example.commerceflow.common.ConflictException;
import com.example.commerceflow.inventory.InventoryService;
import com.example.commerceflow.messaging.OrderEventOutbox;
import com.example.commerceflow.order.CustomerOrder;
import com.example.commerceflow.order.OrderService;
import com.example.commerceflow.order.OrderView;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private final PaymentEventRepository events;
    private final OrderService orders;
    private final InventoryService inventory;
    private final AuditService audit;
    private final OrderEventOutbox outbox;

    public PaymentService(
            PaymentEventRepository events,
            OrderService orders,
            InventoryService inventory,
            AuditService audit,
            OrderEventOutbox outbox) {
        this.events = events;
        this.orders = orders;
        this.inventory = inventory;
        this.audit = audit;
        this.outbox = outbox;
    }

    @Transactional
    public OrderView handle(String eventId, UUID orderId, BigDecimal amount, PaymentResult result) {
        events.acquireGatewayEventLock(eventId);
        var duplicate = events.findByGatewayEventId(eventId);
        if (duplicate.isPresent()) return replay(duplicate.get(), orderId, amount, result);

        CustomerOrder order = orders.locked(orderId);
        if (order.getTotalAmount().compareTo(amount) != 0) throw new ConflictException("支付金额与订单金额不一致");

        events.save(new PaymentEvent(eventId, order, amount, result));
        if (result == PaymentResult.SUCCESS) {
            order.getItems().forEach(item -> inventory.confirm(item.getProductId(), item.getQuantity()));
            order.markPaid();
            audit.record("simulated-payment", "PAYMENT_SUCCEEDED", "ORDER", orderId, "event=" + eventId);
            outbox.recordPaid(order);
        } else {
            audit.record("simulated-payment", "PAYMENT_FAILED", "ORDER", orderId, "event=" + eventId);
        }
        return OrderView.from(order);
    }

    private OrderView replay(PaymentEvent event, UUID orderId, BigDecimal amount, PaymentResult result) {
        if (!event.matches(orderId, amount, result)) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_EVENT_CONFLICT", "支付事件号已绑定其他回调载荷");
        }
        return OrderView.from(event.getOrder());
    }
}
