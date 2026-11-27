package com.moagonggu.backend.order;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import com.moagonggu.backend.order.OrderDtos.AddressResponse;
import com.moagonggu.backend.order.OrderDtos.OrderResponse;
import java.math.BigDecimal;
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

@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)
class OrderControllerApiTests {
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private OrderService service;

    private MockHttpSession session() {
        var principal = new MemberPrincipal(UUID.randomUUID(), "member");
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(principal)));
        return session;
    }

    @Test
    void orderSubmissionRequiresAnAuthenticatedSessionAndCsrf() throws Exception {
        UUID groupId = UUID.randomUUID();
        String body = """
            {"items":[{"productId":"%s","quantity":1}]}
            """.formatted(UUID.randomUUID());
        mvc.perform(post("/api/group-buys/{id}/orders", groupId).with(csrf())
                .contentType("application/json").content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/group-buys/{id}/orders", groupId).session(session())
                .contentType("application/json").content(body))
            .andExpect(status().isForbidden());

        UUID orderId = UUID.randomUUID();
        when(service.create(eq(groupId), any(), any())).thenReturn(new OrderResponse(
            orderId, groupId, "공구", com.moagonggu.backend.domain.enums.OrderStatus.PENDING,
            new BigDecimal("10.00"), null, List.of(), null));
        mvc.perform(post("/api/group-buys/{id}/orders", groupId).session(session()).with(csrf())
                .contentType("application/json").content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(orderId.toString()))
            .andExpect(jsonPath("$.status").value("PENDING"));
        verify(service).create(eq(groupId), any(), any());
    }

    @Test
    void orderReadsRequireTheMemberSession() throws Exception {
        mvc.perform(get("/api/me/orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/orders/{id}", UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/group-buys/{id}/my-order",UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/{id}/orders/{orderId}",UUID.randomUUID(),UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void existingOrderEndpointReturnsExactOwnedRecordAndNoContentWhenAbsent() throws Exception {
        UUID groupId=UUID.randomUUID(),orderId=UUID.randomUUID();
        when(service.findMineForGroup(eq(groupId),any())).thenReturn(java.util.Optional.empty());
        mvc.perform(get("/api/group-buys/{id}/my-order",groupId).session(session())).andExpect(status().isNoContent());
        var order=new OrderResponse(orderId,groupId,"Group",com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED,BigDecimal.TEN,null,List.of(),new AddressResponse("TEST RECIPIENT","00000000000","00000","TEST ADDRESS",null));
        when(service.findMineForGroup(eq(groupId),any())).thenReturn(java.util.Optional.of(order));
        mvc.perform(get("/api/group-buys/{id}/my-order",groupId).session(session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(orderId.toString())).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void bankAndLeaderOrdersArePrivateAndMutationsNeedCsrf() throws Exception {
        UUID id=UUID.randomUUID();
        mvc.perform(get("/api/me/group-buys/{id}/bank",id)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/{id}/orders",id)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/group-buys/{id}/order-policy",id)).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/group-buys/{id}/bank",id).session(session()).contentType("application/json")
            .content("{\"bankName\":\"TEST BANK\",\"accountNumber\":\"0000000000\",\"accountHolder\":\"TEST HOLDER\",\"paymentHours\":24}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/confirm-payment",id).session(session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/cancel",id).session(session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/leader-cancel",id).session(session()).contentType("application/json").content("{\"reason\":\"Reason\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/orders/{id}/leader-cancel",id).with(csrf()).contentType("application/json").content("{\"reason\":\"Reason\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void orderNoLongerRequiresAddressWhileAccountPolicyAndCancelReasonAreValidated() throws Exception {
        String body="""
            {"items":[{"productId":"%s","quantity":1}]}
            """.formatted(UUID.randomUUID());
        UUID groupId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(service.create(eq(groupId), any(), any())).thenReturn(new OrderResponse(orderId, groupId, "공구",
            com.moagonggu.backend.domain.enums.OrderStatus.PENDING, BigDecimal.TEN, null, List.of(), null));
        mvc.perform(post("/api/group-buys/{id}/orders",groupId).session(session()).with(csrf()).contentType("application/json").content(body))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.shippingAddress").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(put("/api/me/group-buys/{id}/bank",UUID.randomUUID()).session(session()).with(csrf()).contentType("application/json")
            .content("{\"bankName\":\"Bank\",\"accountNumber\":\"abc\",\"accountHolder\":\"Holder\",\"paymentHours\":0}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/me/orders/{id}/leader-cancel",UUID.randomUUID()).session(session()).with(csrf()).contentType("application/json").content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
        verify(service).create(eq(groupId), any(), any());
        verifyNoMoreInteractions(service);
    }

    @Test
    void leaderCancelReturnsRetainedOrderAndReasonValidationUsesExistingSecurity() throws Exception {
        UUID id=UUID.randomUUID();
        var response=new OrderResponse(id,UUID.randomUUID(),"Group",com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED,
            BigDecimal.TEN,null,List.of(),new AddressResponse("TEST RECIPIENT","00000000000","00000","TEST ADDRESS",null),null,null,null,"Leader reason",java.time.Instant.parse("2026-10-23T00:00:00Z"));
        when(service.leaderCancel(eq(id),any(),any())).thenReturn(response);
        mvc.perform(post("/api/me/orders/{id}/leader-cancel",id).session(session()).with(csrf()).contentType("application/json").content("{\"reason\":\"Leader reason\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()))
            .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancellationReason").value("Leader reason"))
            .andExpect(jsonPath("$.cancelledAt").value("2026-10-23T00:00:00Z"));
    }
}
