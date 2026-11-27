package com.moagonggu.backend.order;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.*;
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

@WebMvcTest(RefundController.class) @Import(SecurityConfig.class)
class RefundControllerApiTests{
    @Autowired MockMvc mvc;@MockitoBean RefundService service;
    MockHttpSession session(){var session=new MockHttpSession();session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(UUID.randomUUID(),"Test member"))));return session;}
    @Test void refundAccountsAndQueueRequireSession()throws Exception{
        mvc.perform(get("/api/me/orders/{id}/refund",UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/{id}/refunds",UUID.randomUUID())).andExpect(status().isUnauthorized());verifyNoInteractions(service);
    }
    @Test void everyRefundWriteRequiresCsrf()throws Exception{
        for(String suffix:new String[]{"","/review","/complete","/reject"})mvc.perform(post("/api/me/orders/{id}/refund"+suffix,UUID.randomUUID()).session(session()).contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());verifyNoInteractions(service);
    }
    @Test void invalidFinancialFieldsAndAmountsAreRejectedWithoutSaving()throws Exception{
        mvc.perform(post("/api/me/orders/{id}/refund",UUID.randomUUID()).session(session()).with(csrf()).contentType("application/json")
            .content("{\"bankName\":\"TEST\",\"accountNumber\":\"invalid\",\"accountHolder\":\"TEST\",\"reason\":\"Test\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/me/orders/{id}/refund/review",UUID.randomUUID()).session(session()).with(csrf()).contentType("application/json")
            .content("{\"receivedAmount\":-1,\"receiptConfirmed\":true}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/me/orders/{id}/refund/complete",UUID.randomUUID()).session(session()).with(csrf()).contentType("application/json")
            .content("{\"reason\":\" \",\"transferConfirmed\":true}")).andExpect(status().isBadRequest());verifyNoInteractions(service);
    }
}
