package com.moagonggu.backend.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SecondPaymentController.class)
@Import(SecurityConfig.class)
class SecondPaymentControllerApiTests {
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private SecondPaymentService service;

    private MockHttpSession session() {
        var principal = new MemberPrincipal(UUID.randomUUID(), "member");
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(principal)));
        return session;
    }

    @Test
    void participantAndHostViewsRequireTheMemberSession() throws Exception {
        mvc.perform(get("/api/me/orders/{orderId}/second-payment", UUID.randomUUID()))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/{groupBuyId}/second-payments", UUID.randomUUID()))
            .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/orders/{orderId}/recipient", UUID.randomUUID()).with(csrf())
                .contentType("application/json").content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/orders/{orderId}/second-payment/report", UUID.randomUUID()).with(csrf()))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void recipientAndLogisticsMutationsKeepCsrfProtection() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        String recipient = """
            {"deliveryMethod":"HOME","recipientName":"TEST RECIPIENT","recipientPhone":"00000000000",
             "postalCode":"00000","addressLine1":"TEST ADDRESS","addressLine2":""}
            """;
        mvc.perform(put("/api/me/orders/{orderId}/recipient", orderId).session(session())
                .contentType("application/json").content(recipient))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/me/orders/{orderId}/recipient", orderId).session(session()).with(csrf())
                .contentType("application/json").content(recipient))
            .andExpect(status().isOk());

        mvc.perform(patch("/api/me/group-buys/{groupBuyId}/logistics", groupId).session(session())
                .contentType("application/json").content("{\"status\":\"ARRIVED\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/me/group-buys/{groupBuyId}/logistics", groupId).session(session()).with(csrf())
                .contentType("application/json").content("{\"status\":\"EXTERNAL_ORDERED\"}"))
            .andExpect(status().isOk());
        mvc.perform(post("/api/me/orders/{orderId}/second-payment/report", UUID.randomUUID()).session(session())
                .with(csrf()))
            .andExpect(status().isOk());
        verify(service).submitRecipient(eq(orderId), any(), any());
        verify(service).advanceLogistics(eq(groupId), any(), any());
        verify(service).reportPayment(any(), any());
    }
}
