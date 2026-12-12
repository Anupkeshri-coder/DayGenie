package com.daygenie.service;

import com.daygenie.model.Notification;
import com.daygenie.model.NotificationStatus;
import com.daygenie.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationDispatcher {

    private static final int MAX_ATTEMPTS = 3;

    private final NotificationRepository notificationRepo;
    private final EmailService emailService;

    /**
     * Sends a single notification asynchronously (off the scheduler thread)
     * using the bounded "notificationExecutor" pool, and records the
     * outcome. Each notification is its own transaction, so one failure
     * can't roll back the others in a batch.
     */
    @Async("notificationExecutor")
    @Transactional
    public void dispatch(Long notificationId) {
        Notification n = notificationRepo.findById(notificationId).orElse(null);
        if (n == null || n.getStatus() != NotificationStatus.PENDING) return;

        n.setAttempts(n.getAttempts() + 1);
        boolean ok = emailService.send(n.getRecipientEmail(), n.getTitle(), n.getMessage());

        if (ok) {
            n.setStatus(NotificationStatus.SENT);
            n.setSentAt(LocalDateTime.now());
        } else if (n.getAttempts() >= MAX_ATTEMPTS) {
            n.setStatus(NotificationStatus.FAILED);
            log.warn("Notification {} failed after {} attempts", n.getId(), n.getAttempts());
        }
        notificationRepo.save(n);
    }
}
