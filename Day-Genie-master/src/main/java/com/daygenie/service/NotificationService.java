package com.daygenie.service;

import com.daygenie.model.Notification;
import com.daygenie.model.NotificationStatus;
import com.daygenie.model.Task;
import com.daygenie.model.User;
import com.daygenie.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private static final int MAX_ATTEMPTS = 3;

    private final NotificationRepository notificationRepo;
    private final NotificationDispatcher dispatcher;

    @Value("${daygenie.notification.reminder-minutes-before:30}")
    private int reminderMinutesBefore;

    /**
     * Schedules a reminder email for a task. Always derives the recipient
     * and owner from the Task's User (set server-side from the JWT
     * principal in TaskService) — never from request input — so a user can
     * never trigger an email to an account they don't own.
     */
    @Transactional
    public void scheduleTaskReminder(Task task) {
        if (task.getUser() == null || task.getUser().getEmail() == null
                || task.getScheduledTime() == null) {
            return;
        }

        // Cancel any previous pending reminder for this task before adding a new one
        cancelPendingForTask(task.getId());

        LocalDateTime fireAt = task.getScheduledTime().minusMinutes(reminderMinutesBefore);
        // If the task is due sooner than the reminder window, notify immediately instead of skipping it
        if (fireAt.isBefore(LocalDateTime.now())) {
            fireAt = LocalDateTime.now();
        }

        User user = task.getUser();
        Notification notification = Notification.builder()
                .user(user)
                .task(task)
                .recipientEmail(user.getEmail())
                .title("Reminder: " + task.getTitle())
                .message(buildMessage(task))
                .scheduledFor(fireAt)
                .status(NotificationStatus.PENDING)
                .build();

        notificationRepo.save(notification);
    }

    /** Used when a task is being permanently deleted — removes its
     *  notification rows outright so the task's FK isn't blocked. */
    @Transactional
    public void deleteAllForTask(Long taskId) {
        if (taskId == null) return;
        notificationRepo.deleteByTaskId(taskId);
    }

    @Transactional
    public void cancelPendingForTask(Long taskId) {
        if (taskId == null) return;
        List<Notification> pending = notificationRepo.findByTaskIdAndStatus(taskId, NotificationStatus.PENDING);
        for (Notification n : pending) {
            n.setStatus(NotificationStatus.CANCELLED);
        }
        notificationRepo.saveAll(pending);
    }

    /** Called by the scheduler poll loop. Hands each due notification off
     *  to the async dispatcher bean (a separate bean is required for
     *  Spring's @Async proxy to actually kick in). */
    @Transactional(readOnly = true)
    public void processDueNotifications() {
        List<Notification> due = notificationRepo.findDueNotifications(LocalDateTime.now(), MAX_ATTEMPTS);
        for (Notification n : due) {
            dispatcher.dispatch(n.getId());
        }
    }

    private String buildMessage(Task task) {
        StringBuilder sb = new StringBuilder();
        sb.append("Your task \"").append(task.getTitle()).append("\" is coming up at ")
                .append(task.getScheduledTime()).append(".");
        if (task.getLocation() != null) {
            sb.append("\nLocation: ").append(task.getLocation());
        }
        if (task.getWeatherSummary() != null && !task.getWeatherSummary().equals("N/A")) {
            sb.append("\nWeather: ").append(task.getWeatherSummary());
        }
        return sb.toString();
    }
}
