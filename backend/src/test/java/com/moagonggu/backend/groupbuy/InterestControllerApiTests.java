package com.moagonggu.backend.groupbuy;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import java.util.List;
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

@WebMvcTest(InterestController.class)
@Import(SecurityConfig.class)
class InterestControllerApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean InterestService service;

    @Test void endpointsRequireLoginAndMutationsRequireCsrf() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.favorites(any())).thenReturn(List.of());
        when(service.follows(any())).thenReturn(List.of());
        when(service.recent(any())).thenReturn(List.of());
        when(service.favorite(eq(id), any())).thenReturn(new InterestService.State(true));
        when(service.unfavorite(eq(id), any())).thenReturn(new InterestService.State(false));
        when(service.follow(eq(id), any())).thenReturn(new InterestService.State(true));

        mvc.perform(get("/api/me/favorites")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/favorites").session(session())).andExpect(status().isOk());
        mvc.perform(put("/api/me/favorites/{id}", id).session(session())).andExpect(status().isForbidden());
        mvc.perform(put("/api/me/favorites/{id}", id).session(session()).with(csrf())).andExpect(status().isOk());
        mvc.perform(delete("/api/me/favorites/{id}", id).session(session()).with(csrf())).andExpect(status().isOk());
        mvc.perform(put("/api/me/follows/{id}", id).session(session()).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/me/recent-group-views/{id}", id).session(session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/me/recent-group-views/{id}", id).session(session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/me/recent-group-views").session(session()).with(csrf())).andExpect(status().isNoContent());
    }

    private MockHttpSession session() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(UUID.randomUUID(), "member"))));
        return session;
    }
}
