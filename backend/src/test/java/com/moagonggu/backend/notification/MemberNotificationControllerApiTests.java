package com.moagonggu.backend.notification;

import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MemberNotificationController.class)
@Import(SecurityConfig.class)
class MemberNotificationControllerApiTests {
    @Autowired private MockMvc mvc;
    @MockitoBean private MemberNotificationService service;

    private MockHttpSession session() {
        var principal = new MemberPrincipal(UUID.randomUUID(), "member");
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(principal)));
        return session;
    }

    @Test
    void inboxRequiresTheMemberSession() throws Exception {
        mvc.perform(get("/api/me/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/notifications").session(session())).andExpect(status().isOk());
    }

    @Test
    void readMutationsRequireCsrfAndSession() throws Exception {
        UUID notificationId = UUID.randomUUID();
        mvc.perform(patch("/api/me/notifications/{id}/read", notificationId).session(session()))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/me/notifications/{id}/read", notificationId).session(session()).with(csrf()))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/me/notifications/read-all").session(session()).with(csrf()))
            .andExpect(status().isOk());
        verify(service).markRead(org.mockito.ArgumentMatchers.eq(notificationId), org.mockito.ArgumentMatchers.any());
        verify(service).markAllRead(org.mockito.ArgumentMatchers.any());
    }
}
