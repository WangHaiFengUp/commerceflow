package com.example.commerceflow.order;

import com.example.commerceflow.audit.AuditService;
import com.example.commerceflow.catalog.Product;
import com.example.commerceflow.catalog.ProductRepository;
import com.example.commerceflow.common.ConflictException;
import com.example.commerceflow.common.NotFoundException;
import com.example.commerceflow.inventory.InventoryService;
import com.example.commerceflow.security.AppUser;
import com.example.commerceflow.security.AppUserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final OrderRepository orders;
    private final ProductRepository products;
    private final AppUserRepository users;
    private final InventoryService inventory;
    private final AuditService audit;
    private final StringRedisTemplate redis;
    private final Duration paymentTimeout;
    private final Duration idempotencyTtl;

    public OrderService(
            OrderRepository orders,
            ProductRepository products,
            AppUserRepository users,
            InventoryService inventory,
            AuditService audit,
            StringRedisTemplate redis,
            @Value("${commerceflow.order.payment-timeout}") Duration paymentTimeout,
            @Value("${commerceflow.idempotency.ttl}") Duration idempotencyTtl) {
        this.orders = orders;
        this.products = products;
        this.users = users;
        this.inventory = inventory;
        this.audit = audit;
        this.redis = redis;
        this.paymentTimeout = paymentTimeout;
        this.idempotencyTtl = idempotencyTtl;
    }

    @Transactional
    public OrderView create(String email, String idempotencyKey, List<OrderLineRequest> requestedItems) {
        String cacheKey = cacheKey(email, idempotencyKey);
        OrderView cached = cachedOrder(email, cacheKey);
        if (cached != null) return cached;

        AppUser user = users.findLockedByEmail(email).orElseThrow(() -> new NotFoundException("用户不存在"));
        var existing = orders.findByUserIdAndIdempotencyKey(user.getId(), idempotencyKey);
        if (existing.isPresent()) return cache(cacheKey, existing.get());

        Map<Long, Integer> quantities = new LinkedHashMap<>();
        requestedItems.forEach(item -> quantities.merge(item.productId(), item.quantity(), Integer::sum));
        if (quantities.values().stream().anyMatch(quantity -> quantity > 100)) {
            throw new ConflictException("单个商品数量不能超过 100");
        }

        Map<Long, Product> selected = new LinkedHashMap<>();
        products.findAllById(quantities.keySet()).forEach(product -> selected.put(product.getId(), product));
        if (selected.size() != quantities.size() || selected.values().stream().anyMatch(product -> !product.isActive())) {
            throw new NotFoundException("商品不存在或已下架");
        }

        CustomerOrder order = new CustomerOrder(user, idempotencyKey, Instant.now().plus(paymentTimeout));
        quantities.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            inventory.reserve(entry.getKey(), entry.getValue());
            order.addItem(selected.get(entry.getKey()), entry.getValue());
        });
        orders.save(order);
        audit.record(email, "ORDER_CREATED", "ORDER", order.getId(), "amount=" + order.getTotalAmount());
        return cache(cacheKey, order);
    }

    @Transactional(readOnly = true)
    public Page<OrderView> list(String email, Pageable pageable) {
        return orders.findByUserEmailIgnoreCase(email, pageable).map(OrderView::from);
    }

    @Transactional(readOnly = true)
    public OrderView get(String email, UUID id) {
        return OrderView.from(owned(email, id));
    }

    @Transactional
    public OrderView ship(String actor, UUID id) {
        CustomerOrder order = locked(id);
        order.ship();
        audit.record(actor, "ORDER_SHIPPED", "ORDER", id, null);
        return OrderView.from(order);
    }

    @Transactional
    public OrderView complete(String email, UUID id) {
        CustomerOrder order = lockedOwned(email, id);
        order.complete();
        audit.record(email, "ORDER_COMPLETED", "ORDER", id, null);
        return OrderView.from(order);
    }

    @Transactional
    public OrderView requestRefund(String email, UUID id) {
        CustomerOrder order = lockedOwned(email, id);
        order.requestRefund();
        audit.record(email, "REFUND_REQUESTED", "ORDER", id, null);
        return OrderView.from(order);
    }

    @Transactional
    public OrderView refund(String actor, UUID id) {
        CustomerOrder order = locked(id);
        order.refund();
        audit.record(actor, "ORDER_REFUNDED", "ORDER", id, "stock is not automatically returned");
        return OrderView.from(order);
    }

    @Transactional
    public int cancelExpired() {
        List<CustomerOrder> expired = orders.findTop100ByStatusAndExpiresAtBeforeOrderByCreatedAtAsc(
                OrderStatus.PENDING_PAYMENT, Instant.now());
        expired.forEach(order -> {
            order.getItems().forEach(item -> inventory.release(item.getProductId(), item.getQuantity()));
            order.cancel();
            audit.record("system", "ORDER_TIMEOUT_CANCELLED", "ORDER", order.getId(), null);
        });
        return expired.size();
    }

    public CustomerOrder locked(UUID id) {
        return orders.findLockedById(id).orElseThrow(() -> new NotFoundException("订单不存在"));
    }

    private CustomerOrder lockedOwned(String email, UUID id) {
        CustomerOrder order = locked(id);
        if (!order.getUser().getEmail().equalsIgnoreCase(email)) throw new NotFoundException("订单不存在");
        return order;
    }

    private CustomerOrder owned(String email, UUID id) {
        return orders.findByIdAndUserEmailIgnoreCase(id, email).orElseThrow(() -> new NotFoundException("订单不存在"));
    }

    private OrderView cachedOrder(String email, String key) {
        try {
            String id = redis.opsForValue().get(key);
            if (id != null) return orders.findByIdAndUserEmailIgnoreCase(UUID.fromString(id), email).map(OrderView::from).orElse(null);
        } catch (DataAccessException ignored) {
            // PostgreSQL unique key remains the source of truth when Redis is unavailable.
        }
        return null;
    }

    private OrderView cache(String key, CustomerOrder order) {
        try {
            redis.opsForValue().set(key, order.getId().toString(), idempotencyTtl);
        } catch (DataAccessException ignored) {
            // Cache failure must not roll back a valid order transaction.
        }
        return OrderView.from(order);
    }

    private String cacheKey(String email, String idempotencyKey) {
        return "commerceflow:order-idempotency:" + email.toLowerCase() + ":" + idempotencyKey;
    }

    public record OrderLineRequest(Long productId, int quantity) {}
}
