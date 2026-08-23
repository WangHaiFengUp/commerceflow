package com.example.commerceflow.notification;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    @Modifying
    @Query(value = """
            insert into notifications(event_id, user_id, type, content)
            values (:eventId, :userId, :type, :content)
            on conflict (event_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("eventId") UUID eventId,
            @Param("userId") Long userId,
            @Param("type") String type,
            @Param("content") String content);

    long countByEventId(UUID eventId);
    Page<Notification> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
}
