package com.moagonggu.backend.groupbuy;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

@WebMvcTest({GroupBuyController.class,MyGroupBuyController.class})
@Import(SecurityConfig.class)
class GroupBuyManagementApiTests {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GroupBuyService service;
    @MockitoBean
    private SearchAnalyticsService searchAnalytics;

    private final UUID groupId = UUID.randomUUID();

    @Test
    void searchDiscoveryEndpointsArePublicAndActualSearchIsRecorded() throws Exception {
        var suggestion = new GroupBuyDtos.SearchSuggestion(groupId, "Apple deal");
        when(service.autocomplete("apple",com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,null,null))
            .thenReturn(java.util.List.of(suggestion));
        when(service.similar("applf",com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,null,null))
            .thenReturn(java.util.List.of(suggestion));
        when(searchAnalytics.popular()).thenReturn(java.util.List.of(new SearchAnalyticsService.PopularSearch("apple",2)));
        when(service.list(eq(0),eq(20),eq(com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING),
                isNull(),eq("apple"),isNull(),isNull(),eq("latest")))
            .thenReturn(new GroupBuyDtos.PageResponse(java.util.List.of(),0,20,0,0));

        mvc.perform(get("/api/group-buys/search/suggestions").param("q","apple").param("status","RECRUITING"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("Apple deal"));
        mvc.perform(get("/api/group-buys/search/similar").param("q","applf").param("status","RECRUITING"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/group-buys/search/popular")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].searchCount").value(2));
        mvc.perform(get("/api/group-buys").param("q","apple").param("status","RECRUITING"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/group-buys").param("q","apple").param("progressStatus","COMPLETED"))
            .andExpect(status().isOk());
        verify(searchAnalytics, times(2)).record(eq("apple"),isNull(),any());
        verify(service).list(eq(0),eq(20),isNull(),isNull(),eq("apple"),isNull(),
            eq(com.moagonggu.backend.domain.enums.GroupBuyProgressStatus.COMPLETED),eq("latest"));
        mvc.perform(get("/api/group-buys").param("sort","popular").param("status","RECRUITING"))
            .andExpect(status().isOk());
        verify(service).list(eq(0),eq(20),eq(com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING),
            isNull(),eq(""),isNull(),isNull(),eq("popular"));
    }

    @Test
    void editPolicyRequiresSessionAndIsResolvedByOwnedGroupService() throws Exception {
        mvc.perform(get("/api/me/group-buys/{id}/edit-policy",groupId)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
        when(service.editPolicy(eq(groupId),any())).thenReturn(new GroupBuyService.EditPolicy(true,true));
        mvc.perform(get("/api/me/group-buys/{id}/edit-policy",groupId).session(session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.inventoryOnly").value(true)).andExpect(jsonPath("$.canExtendRecruitment").value(true));
    }

    private MockHttpSession session() {
        var principal = new MemberPrincipal(UUID.randomUUID(), "member");
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(principal)));
        return session;
    }

    @Test
    void updateAndDeleteRequireSessionAndCsrf() throws Exception {
        String request = """
            {
              "title":"Updated title",
              "description":"Description",
              "type":"ORDER",
              "recruitmentStartsAt":"2099-01-01T00:00:00Z",
              "recruitmentEndsAt":"2099-02-01T00:00:00Z",
              "products":[{"name":"Item","unitPrice":10.00,"stockQuantity":2}]
            }
            """;
        mvc.perform(put("/api/group-buys/{id}", groupId).with(csrf())
                .contentType("application/json").content(request))
            .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/group-buys/{id}", groupId).session(session())
                .contentType("application/json").content(request))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/group-buys/{id}", groupId).session(session()).with(csrf())
                .contentType("application/json").content(request))
            .andExpect(status().isOk());
        mvc.perform(delete("/api/group-buys/{id}", groupId).session(session()))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/api/group-buys/{id}", groupId).session(session()).with(csrf()))
            .andExpect(status().isNoContent());

        verify(service).update(eq(groupId), any(GroupBuyDtos.UpdateRequest.class), any());
        verify(service).delete(eq(groupId), any());
    }
}
