package com.moagonggu.backend.notification;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.moagonggu.backend.repository.GroupBuyRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GroupDeadlineReminderJobTests {
    @Test void jobQueriesOnlyTheNextTwentyFourHoursAndDelegatesEachCandidate() {
        GroupBuyRepository groups = mock(GroupBuyRepository.class);
        GroupDeadlineReminderService reminders = mock(GroupDeadlineReminderService.class);
        UUID id = UUID.randomUUID(); when(groups.findDeadlineReminderCandidateIds(any(), any())).thenReturn(List.of(id));
        new GroupDeadlineReminderJob(groups, reminders).run();
        ArgumentCaptor<Instant> now = ArgumentCaptor.forClass(Instant.class), cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(groups).findDeadlineReminderCandidateIds(now.capture(), cutoff.capture());
        org.junit.jupiter.api.Assertions.assertEquals(24, java.time.Duration.between(now.getValue(), cutoff.getValue()).toHours());
        verify(reminders).notifyFavorites(id);
    }
}
