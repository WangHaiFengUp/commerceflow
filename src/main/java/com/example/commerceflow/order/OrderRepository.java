package com.example.commerceflow.order;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {
    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<CustomerOrder> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<CustomerOrder> findByIdAndUserEmailIgnoreCase(UUID id, String email);

    Page<CustomerOrder> findByUserEmailIgnoreCase(String email, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"items", "items.product"})
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> findLockedById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<CustomerOrder> findTop100ByStatusAndExpiresAtBeforeOrderByCreatedAtAsc(OrderStatus status, Instant before);
}
