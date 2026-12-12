package com.daygenie.repository;

import com.daygenie.model.Notification;
import com.daygenie.model.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Notifications that are due and haven't been sent/cancelled yet. */
    @Query("SELECT n FROM Notification n WHERE n.status = 'PENDING' " +
            "AND n.scheduledFor <= :now AND n.attempts < :maxAttempts")
    List<Notification> findDueNotifications(@Param("now") LocalDateTime now,
                                             @Param("maxAttempts") int maxAttempts);

    List<Notification> findByTaskIdAndStatus(Long taskId, NotificationStatus status);

    List<Notification> findByUserIdOrderByScheduledForDesc(Long userId);

    /** Removes all notification rows for a task — used when the task itself
     *  is deleted, since the FK would otherwise block deletion. */
    void deleteByTaskId(Long taskId);
}
