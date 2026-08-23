package com.example.commerceflow.messaging;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
    @Query(value = """
            select * from outbox_events
            where published_at is null
            order by created_at
            limit 50
            for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> lockPending();

    Optional<OutboxEvent> findByAggregateId(UUID aggregateId);
    long countByAggregateId(@Param("aggregateId") UUID aggregateId);
}
