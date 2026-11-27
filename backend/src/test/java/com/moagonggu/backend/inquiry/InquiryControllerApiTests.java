package com.moagonggu.backend.inquiry;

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
import java.math.BigDecimal;
import java.time.Instant;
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

@WebMvcTest(InquiryController.class)
@Import(SecurityConfig.class)
class InquiryControllerApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean InquiryService inquiries;

    @Test
    void inquiryEndpointsRequireAuthenticationAndMutationsRequireCsrf() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID inquiryId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        var view = new InquiryService.InquiryView(inquiryId, orderId, UUID.randomUUID(), "공구",
            com.moagonggu.backend.domain.enums.OrderStatus.CONFIRMED, "참여자", BigDecimal.TEN,
            InquiryService.InquiryStatus.WAITING, Instant.now(), List.of());
        org.mockito.Mockito.when(inquiries.create(eq(orderId), eq("문의"), any())).thenReturn(view);
        org.mockito.Mockito.when(inquiries.listForGroup(eq(groupId), any()))
            .thenReturn(new InquiryService.GroupInquiryList(0, List.of()));

        mvc.perform(get("/api/me/orders/{id}/inquiries", orderId)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/{id}/inquiries", groupId)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/orders/{id}/inquiries", orderId).session(session())
            .contentType("application/json").content("{\"content\":\"문의\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/inquiries", orderId).session(session()).with(csrf())
            .contentType("application/json").content("{\"content\":\"문의\"}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/me/orders/{id}/inquiries/{inquiryId}/answer", orderId, inquiryId)
            .session(session()).with(csrf()).contentType("application/json")
            .content("{\"content\":\"답변\"}"))
            .andExpect(status().isOk());
        mvc.perform(post("/api/me/orders/{id}/inquiries/{inquiryId}/answer", orderId, inquiryId)
            .session(session()).contentType("application/json").content("{\"content\":\"답변\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/me/group-buys/{id}/inquiries", groupId).session(session()))
            .andExpect(status().isOk());
        verify(inquiries).create(eq(orderId), eq("문의"), any());
        verify(inquiries).answer(eq(orderId), eq(inquiryId), eq("답변"), any());
        verify(inquiries).listForGroup(eq(groupId), any());
    }

    private MockHttpSession session() {
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(UUID.randomUUID(), "member"))));
        return session;
    }
}
