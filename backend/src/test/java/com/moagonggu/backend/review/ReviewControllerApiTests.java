package com.moagonggu.backend.review;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReviewController.class)
@Import(SecurityConfig.class)
class ReviewControllerApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean ReviewService reviews;

    @Test
    void reviewEndpointsRequireAuthenticationAndCsrfForSubmission() throws Exception {
        UUID orderId = UUID.randomUUID();
        mvc.perform(get("/api/me/orders/{id}/reviews", orderId)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/orders/{id}/reviews", orderId).session(session())
            .contentType("application/json").content("{\"rating\":5}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/reviews", orderId).session(session()).with(csrf())
            .contentType("application/json").content("{\"rating\":0}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/me/orders/{id}/reviews", orderId).session(session()).with(csrf())
            .contentType("application/json").content("{\"rating\":5,\"content\":\"좋아요\"}"))
            .andExpect(status().isOk());
        verify(reviews).submit(eq(orderId), eq(5), eq("좋아요"), any());
    }

    private MockHttpSession session() {
        MockHttpSession session = new MockHttpSession();
        var principal = new MemberPrincipal(UUID.randomUUID(), "회원");
        var auth = new EmailAuthenticationToken(principal);
        session.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(auth));
        return session;
    }
}
