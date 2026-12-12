package com.daygenie.scheduler;

import com.daygenie.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationScheduler {

    private final NotificationService notificationService;

    /** Checks for due reminders every 60 seconds and dispatches them. */
    @Scheduled(fixedRate = 60_000, initialDelay = 30_000)
    public void checkDueNotifications() {
        try {
            notificationService.processDueNotifications();
        } catch (Exception e) {
            // Never let a scheduling failure kill the periodic task itself
            log.error("Notification poll failed: {}", e.getMessage());
        }
    }
}
