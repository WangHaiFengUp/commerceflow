package com.example.commerceflow.payment;

import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {
    Optional<PaymentEvent> findByGatewayEventId(String gatewayEventId);
    long countByGatewayEventId(String gatewayEventId);

    @Query(value = "select pg_advisory_xact_lock(hashtextextended(:gatewayEventId, 0))", nativeQuery = true)
    Object acquireGatewayEventLock(@Param("gatewayEventId") String gatewayEventId);
}
