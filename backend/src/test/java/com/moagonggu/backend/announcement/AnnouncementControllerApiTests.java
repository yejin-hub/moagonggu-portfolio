package com.moagonggu.backend.announcement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(AnnouncementController.class)
@Import(SecurityConfig.class)
class AnnouncementControllerApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean AnnouncementService announcements;

    @Test
    void endpointsRequireAuthenticationAndMutationsRequireCsrf() throws Exception {
        UUID groupId = UUID.randomUUID();
        UUID announcementId = UUID.randomUUID();
        var view = new AnnouncementService.AnnouncementView(announcementId, "제목", "내용", Instant.now(), Instant.now());
        org.mockito.Mockito.when(announcements.create(eq(groupId), eq("제목"), eq("내용"), any())).thenReturn(view);

        mvc.perform(get("/api/group-buys/{id}/announcements", groupId))
            .andExpect(status().isUnauthorized()).andExpect(content().string(""));
        mvc.perform(post("/api/group-buys/{id}/announcements", groupId).session(session())
            .contentType("application/json").content("{\"title\":\"제목\",\"content\":\"내용\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/group-buys/{id}/announcements", groupId).session(session()).with(csrf())
            .contentType("application/json").content("{\"title\":\"제목\",\"content\":\"내용\"}"))
            .andExpect(status().isCreated());
        mvc.perform(put("/api/group-buys/{id}/announcements/{noticeId}", groupId, announcementId)
            .session(session()).with(csrf()).contentType("application/json")
            .content("{\"title\":\"수정\",\"content\":\"내용\"}"))
            .andExpect(status().isOk());
        mvc.perform(delete("/api/group-buys/{id}/announcements/{noticeId}", groupId, announcementId)
            .session(session()).with(csrf())).andExpect(status().isNoContent());

        verify(announcements).create(eq(groupId), eq("제목"), eq("내용"), any());
        verify(announcements).update(eq(groupId), eq(announcementId), eq("수정"), eq("내용"), any());
        verify(announcements).delete(eq(groupId), eq(announcementId), any());
    }

    @Test
    void deniedDirectReadDoesNotExposeAnnouncementContent() throws Exception {
        UUID groupId = UUID.randomUUID();
        org.mockito.Mockito.when(announcements.list(eq(groupId), any()))
            .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "공지 조회 권한이 없습니다."));

        mvc.perform(get("/api/group-buys/{id}/announcements", groupId).session(session()))
            .andExpect(status().isForbidden())
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("비공개 공지 본문"))));
    }

    private MockHttpSession session() {
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(UUID.randomUUID(), "member"))));
        return session;
    }
}
