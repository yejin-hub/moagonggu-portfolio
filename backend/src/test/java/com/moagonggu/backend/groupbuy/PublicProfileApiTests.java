package com.moagonggu.backend.groupbuy;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.review.TrustService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PublicProfileController.class)
@Import(SecurityConfig.class)
class PublicProfileApiTests {
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private UserRepository users;
    @MockitoBean
    private GroupBuyRepository groups;
    @MockitoBean
    private TrustService trust;

    @Test
    void returnsOnlyPublicProfileFieldsAndFiltersSoftDeletedGroups() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = mock(User.class);
        when(user.getId()).thenReturn(userId);
        when(user.getDisplayName()).thenReturn("공개 닉네임");
        when(user.getCreatedAt()).thenReturn(Instant.parse("2022-01-01T00:00:00Z"));
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(users.findById(userId)).thenReturn(Optional.of(user));
        when(groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(userId)).thenReturn(List.of());
        when(groups.countByLeader_IdAndDeletedAtIsNull(userId)).thenReturn(0L);
        when(trust.forProfile(userId)).thenReturn(new TrustService.TrustSummary(
            null, false, 0, 0, 0, null, List.of()));

        mvc.perform(get("/api/profiles/{id}", userId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nickname").value("공개 닉네임"))
            .andExpect(jsonPath("$.joinedAt").exists())
            .andExpect(jsonPath("$.groupBuyCount").value(0))
            .andExpect(jsonPath("$.groupBuys").isArray())
            .andExpect(jsonPath("$.trustScore").isEmpty())
            .andExpect(jsonPath("$.trustDataSufficient").value(false))
            .andExpect(jsonPath("$.completedTransactionCount").value(0))
            .andExpect(jsonPath("$.reviews").isArray())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.avatarUrl").doesNotExist());
        verify(groups).findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(userId);
        verify(groups).countByLeader_IdAndDeletedAtIsNull(userId);
        verify(trust).forProfile(userId);
    }

    @Test
    void doesNotExposeProfilesForInactiveAccounts() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = mock(User.class);
        when(user.getStatus()).thenReturn(UserStatus.DELETED);
        when(users.findById(userId)).thenReturn(Optional.of(user));
        mvc.perform(get("/api/profiles/{id}", userId)).andExpect(status().isNotFound());
        verifyNoInteractions(groups);
    }
}
