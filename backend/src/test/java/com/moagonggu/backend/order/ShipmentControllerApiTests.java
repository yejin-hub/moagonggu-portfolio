package com.moagonggu.backend.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

@WebMvcTest(ShipmentController.class)
@Import(SecurityConfig.class)
class ShipmentControllerApiTests {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ShipmentService service;

    private MockHttpSession session() {
        var principal = new MemberPrincipal(UUID.randomUUID(), "member");
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(principal)));
        return session;
    }

    @Test
    void shipmentReadsRequireAnAuthenticatedSession() throws Exception {
        mvc.perform(get("/api/me/group-buys/{id}/shipments", UUID.randomUUID()))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/orders/{id}/shipment", UUID.randomUUID()))
            .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void mutationsRequireSessionAndCsrfAndAcceptOnlyValidRequests() throws Exception {
        UUID orderId = UUID.randomUUID();
        mvc.perform(post("/api/me/orders/{id}/shipment/preparing", orderId).session(session()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/shipment/preparing", orderId).with(csrf()))
            .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/me/orders/{id}/shipment", orderId).session(session()).with(csrf())
                .contentType("application/json").content("{\"carrier\":\"\",\"trackingNumber\":\"\"}"))
            .andExpect(status().isBadRequest());
        when(service.startPreparing(eq(orderId), any())).thenReturn(null);
        mvc.perform(post("/api/me/orders/{id}/shipment/preparing", orderId).session(session()).with(csrf()))
            .andExpect(status().isOk());
        when(service.listForGroup(any(), any())).thenReturn(List.of());
        mvc.perform(get("/api/me/group-buys/{id}/shipments", UUID.randomUUID()).session(session()))
            .andExpect(status().isOk());
    }

    @Test
    void receiptConfirmationRequiresAuthenticationAndCsrf() throws Exception {
        UUID orderId = UUID.randomUUID();
        mvc.perform(post("/api/me/orders/{id}/shipment/receipt-confirmation", orderId).with(csrf()))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/orders/{id}/shipment/receipt-confirmation", orderId).session(session()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/shipment/receipt-confirmation", orderId)
            .session(session()).with(csrf())).andExpect(status().isOk());
        org.mockito.Mockito.verify(service).confirmReceipt(eq(orderId), any());
    }
}
