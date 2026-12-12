package com.socialshuffle.repository;

import com.socialshuffle.model.NotificationItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface NotificationItemRepository extends JpaRepository<NotificationItem, String> {

    List<NotificationItem> findAllByOrderByTimestampDesc();

    @Query("SELECT n FROM NotificationItem n WHERE n.id NOT LIKE 'notif-otp-%' ORDER BY n.timestamp DESC")
    List<NotificationItem> findVisibleOrderByTimestampDesc();

    @Query("SELECT n FROM NotificationItem n "
            + "WHERE n.id NOT LIKE 'notif-otp-%' "
            + "AND (n.userId = 'role:admin' "
            + "OR n.type IN ('admin_safety', 'admin_feedback', 'admin_capacity', 'system') "
            + "OR n.id LIKE 'notif-admin-%') "
            + "ORDER BY n.timestamp DESC")
    List<NotificationItem> findVisibleForAdmin();

    @Query("SELECT n FROM NotificationItem n "
            + "WHERE n.id NOT LIKE 'notif-otp-%' "
            + "AND COALESCE(n.userId, '') <> 'role:admin' "
            + "AND n.id NOT LIKE 'notif-admin-%' "
            + "AND COALESCE(n.type, '') NOT IN ('admin_safety', 'admin_feedback', 'admin_capacity', 'system') "
            + "AND (LOWER(COALESCE(n.recipientEmail, '')) = LOWER(:email) "
            + "OR n.userId = :userId "
            + "OR n.userId = 'role:participant' "
            + "OR (COALESCE(n.recipientEmail, '') = '' AND n.type IN ('event', 'library', 'announcement', 'community'))) "
            + "ORDER BY n.timestamp DESC")
    List<NotificationItem> findVisibleForParticipant(@Param("email") String email, @Param("userId") String userId);

    List<NotificationItem> findByReadFalse();

    List<NotificationItem> findByRecipientEmailOrderByTimestampDesc(String recipientEmail);

    List<NotificationItem> findByRecipientEmailIgnoreCaseOrderByTimestampDesc(String recipientEmail);

    List<NotificationItem> findByEventIdOrderByTimestampDesc(String eventId);

    @Transactional
    @Modifying
    @Query("UPDATE NotificationItem n SET n.read = true WHERE n.read = false")
    int markAllReadFast();

    @Transactional
    @Modifying
    @Query("UPDATE NotificationItem n SET n.read = true WHERE n.read = false "
            + "AND (n.userId = 'role:admin' OR n.type IN ('admin_safety', 'admin_feedback', 'admin_capacity', 'system') OR n.id LIKE 'notif-admin-%')")
    int markAdminReadFast();

    @Transactional
    @Modifying
    @Query("UPDATE NotificationItem n SET n.read = true WHERE n.read = false "
            + "AND COALESCE(n.userId, '') <> 'role:admin' "
            + "AND (LOWER(COALESCE(n.recipientEmail, '')) = LOWER(:email) OR n.userId = :userId)")
    int markParticipantReadFast(@Param("email") String email, @Param("userId") String userId);
}
