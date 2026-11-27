package com.moagonggu.backend.notification;

import com.moagonggu.backend.repository.GroupBuyRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class GroupDeadlineReminderJob {
    private final GroupBuyRepository groups;
    private final GroupDeadlineReminderService reminders;
    public GroupDeadlineReminderJob(GroupBuyRepository groups, GroupDeadlineReminderService reminders) {
        this.groups = groups; this.reminders = reminders;
    }

    @Scheduled(fixedDelayString = "${group-buys.deadline-reminder-delay-ms:300000}",
        initialDelayString = "${group-buys.deadline-reminder-initial-delay-ms:60000}")
    public void run() {
        Instant now = Instant.now();
        for (var groupId : groups.findDeadlineReminderCandidateIds(now, now.plus(Duration.ofHours(24)))) {
            try { reminders.notifyFavorites(groupId); }
            catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass()).warn("Group deadline reminder failed; retry next run ({})",
                    failure.getClass().getSimpleName());
            }
        }
    }
}
