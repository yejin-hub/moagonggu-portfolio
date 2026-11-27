package com.moagonggu.backend.auth;

import com.moagonggu.backend.*;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.groupbuy.*;
import com.moagonggu.backend.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.MediaType;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({AuthController.class,GroupBuyController.class,MyGroupBuyController.class,HealthController.class})
@Import({SecurityConfig.class,KakaoOAuth2Config.class,CurrentUserResolver.class,GroupBuyService.class,
    com.moagonggu.backend.groupbuy.RecruitmentState.class})
@TestPropertySource(properties={"moagonggu.oauth.kakao.client-id=test-client","moagonggu.oauth.kakao.client-secret=test-secret",
    "moagonggu.oauth.naver.client-id=test-naver-client","moagonggu.oauth.naver.client-secret=test-naver-secret"})
class AuthApiTests {
    @Autowired MockMvc mvc;
    @Autowired ClientRegistrationRepository registrations;
    @MockitoBean KakaoOAuth2UserService kakaoUsers;
    @MockitoBean org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient<
        org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest> tokens;
    @MockitoBean UserRepository users;
    @MockitoBean GroupBuyRepository groups;
    @MockitoBean GroupBuyOrderRepository orders;
    @MockitoBean GroupBuyFavoriteRepository favorites;
    @MockitoBean com.moagonggu.backend.repository.OrderItemRepository orderItems;
    @MockitoBean com.moagonggu.backend.repository.ShipmentRepository shipments;
    @MockitoBean com.moagonggu.backend.repository.GroupBuyLogisticsRepository logistics;
    @MockitoBean ProductRepository products;
    @MockitoBean com.moagonggu.backend.repository.CategoryRepository categories;
    @MockitoBean com.moagonggu.backend.storage.ImageService images;
    @MockitoBean SearchAnalyticsService searchAnalytics;
    @BeforeEach void locks() { when(users.lockById(any())).thenAnswer(i -> users.findById(i.getArgument(0))); }
    UUID id = UUID.randomUUID();
    String body = """
        {"title":"title","type":"ORDER","recruitmentStartsAt":"2099-01-01T00:00:00Z",
         "recruitmentEndsAt":"2099-02-01T00:00:00Z",
         "leaderId":"00000000-0000-0000-0000-000000000000",
         "products":[{"name":"item","unitPrice":10.50,"stockQuantity":2}]}
        """;

    User member(UserStatus status) {
        User user = new User(null,"member",null,status); ReflectionTestUtils.setField(user,"id",id); user.changeNickname("member"); return user;
    }
    MockHttpSession session() {
        return session("kakao");
    }
    MockHttpSession session(String provider) {
        MemberPrincipal principal = new MemberPrincipal(id,"member");
        var auth = new OAuth2AuthenticationToken(principal,principal.getAuthorities(),provider);
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(auth));
        return session;
    }
    @Test void anonymousMeAndCsrfArePublic() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isOk())
            .andExpect(jsonPath("$.authenticated").value(false)).andExpect(jsonPath("$.user").isEmpty())
            .andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
            .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN")).andExpect(jsonPath("$.token").isNotEmpty());
    }
    @Test void profileUsesInternalMemberAndHidesPrivateData() throws Exception {
        when(users.findById(id)).thenReturn(Optional.of(member(UserStatus.ACTIVE)));
        mvc.perform(get("/api/auth/me").session(session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.user.id").value(id.toString()))
            .andExpect(jsonPath("$.user.displayName").value("member"))
            .andExpect(jsonPath("$.user.email").doesNotExist());
    }
    @Test void accountDetailsArePrivateAndPublicSessionStillHidesEmail() throws Exception {
        mvc.perform(get("/api/me/account")).andExpect(status().isUnauthorized());
        User user=member(UserStatus.ACTIVE);when(users.findById(id)).thenReturn(Optional.of(user));
        mvc.perform(get("/api/me/account").session(session())).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.displayName").value("member")).andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }
    @Test void activeMemberCreatesAsServerResolvedLeader() throws Exception {
        User user = member(UserStatus.ACTIVE); when(users.findById(id)).thenReturn(Optional.of(user));
        when(groups.save(any())).thenAnswer(i -> {
            GroupBuy g = i.getArgument(0); ReflectionTestUtils.setField(g,"id",UUID.randomUUID());
            when(groups.findByIdAndDeletedAtIsNull(g.getId())).thenReturn(Optional.of(g));
            when(groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(id)).thenReturn(List.of(g));
            return g;
        });
        when(products.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        var created=mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andExpect(header().exists("Location")).andReturn();
        verify(groups).save(argThat(g -> g.getLeader() == user));
        mvc.perform(get(created.getResponse().getHeader("Location"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.groupBuy.title").value("title"));
        mvc.perform(get("/api/me/group-buys/created").session(session())).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].title").value("title"));
    }
    @Test void myGroupBuyListsUseOnlyAuthenticatedMemberIdentity() throws Exception {
        User user = member(UserStatus.ACTIVE);
        when(users.findById(id)).thenReturn(Optional.of(user));
        GroupBuy created = new GroupBuy("created by me",null,user,GroupBuyStatus.RECRUITING,
            java.time.Instant.parse("2099-01-01T00:00:00Z"),java.time.Instant.parse("2099-02-01T00:00:00Z"),GroupBuyType.ORDER);
        ReflectionTestUtils.setField(created,"id",UUID.randomUUID());
        when(groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(id)).thenReturn(List.of(created));
        when(orders.findByParticipant_IdAndStatusNotAndGroupBuy_DeletedAtIsNullOrderByCreatedAtDesc(id,OrderStatus.CANCELLED))
            .thenReturn(List.of(new GroupBuyOrder(created,user,OrderStatus.CONFIRMED,java.math.BigDecimal.TEN)));
        mvc.perform(get("/api/me/group-buys/created").session(session("naver")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("created by me"));
        verify(groups).findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(id);

        mvc.perform(get("/api/me/group-buys/participating").session(session("naver")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("created by me"));
        verify(orders).findByParticipant_IdAndStatusNotAndGroupBuy_DeletedAtIsNullOrderByCreatedAtDesc(id,OrderStatus.CANCELLED);
    }
    @Test void anonymousCannotReadMemberGroupBuys() throws Exception {
        mvc.perform(get("/api/me/group-buys/created")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/group-buys/participating")).andExpect(status().isUnauthorized());
        verifyNoInteractions(groups,orders);
    }
    @Test void publicCatalogSupportsSearchFiltersPaginationAndLatestSort() throws Exception {
        when(groups.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class)))
            .thenReturn(org.springframework.data.domain.Page.empty());
        mvc.perform(get("/api/group-buys").param("q","title%_").param("page","2").param("size","12")
            .param("status","RECRUITING").param("type","ORDER"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(2)).andExpect(jsonPath("$.content").isEmpty());
        var filter = org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);
        var pagination = org.mockito.ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
        verify(groups).findAll(filter.capture(),pagination.capture());
        assertEquals(2,pagination.getValue().getPageNumber()); assertEquals(12,pagination.getValue().getPageSize());
        assertEquals(org.springframework.data.domain.Sort.Direction.DESC,pagination.getValue().getSort().getOrderFor("createdAt").getDirection());
        var root = mock(jakarta.persistence.criteria.Root.class);
        var cb = mock(jakarta.persistence.criteria.CriteriaBuilder.class);
        var title = mock(jakarta.persistence.criteria.Path.class);
        when(root.get("title")).thenReturn(title);
        when(cb.lower(title)).thenReturn(title);
        filter.getValue().toPredicate(root,null,cb);
        verify(cb).like(title,"%title\\%\\_%",'\\');
        verify(cb).equal(root.get("type"),GroupBuyType.ORDER);
        verify(cb).equal(root.get("status"),GroupBuyStatus.RECRUITING);
    }
    @Test void invalidPaginationSearchAndUnknownDetailAreHandled() throws Exception {
        mvc.perform(get("/api/group-buys").param("page","-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group-buys").param("size","101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group-buys").param("q","a".repeat(201))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group-buys").param("type","invalid")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group-buys/"+UUID.randomUUID())).andExpect(status().isNotFound());
    }
    @Test void invalidCreateDatesPricesQuantitiesAndSlotsNeverSave() throws Exception {
        when(users.findById(id)).thenReturn(Optional.of(member(UserStatus.ACTIVE)));
        for (String invalid : List.of(body.replace("2099-02-01T00:00:00Z","2098-01-01T00:00:00Z"),
            body.replace("2099-02-01T00:00:00Z","2000-01-01T00:00:00Z"),
            body.replace("10.50","-1"),body.replace("10.50","1.001"),body.replace("\"stockQuantity\":2","\"stockQuantity\":0"),
            body.replace("\"ORDER\"","\"SLOT\""),body.replace("\"title\":\"title\"","\"title\":\" \""))) {
            mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest());
        }
        String slotRequest=body.replace("\"ORDER\"","\"SLOT\"")
            .replace("\"stockQuantity\":2","\"stockQuantity\":1,\"slotCode\":\"A\"");
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(slotRequest))
            .andExpect(status().isBadRequest());
        verify(groups,never()).save(any()); verifyNoInteractions(products);
    }
    @Test void submissionRetryReturnsSameGroupAndDifferentBodyConflicts() throws Exception {
        User user=member(UserStatus.ACTIVE); when(users.findById(id)).thenReturn(Optional.of(user));
        UUID key=UUID.randomUUID(); var saved=new java.util.concurrent.atomic.AtomicReference<GroupBuy>();
        when(groups.findByLeader_IdAndSubmissionKey(id,key)).thenAnswer(i -> Optional.ofNullable(saved.get()));
        when(groups.save(any())).thenAnswer(i -> {
            GroupBuy group=i.getArgument(0); ReflectionTestUtils.setField(group,"id",UUID.randomUUID()); saved.set(group);
            when(groups.findByIdAndDeletedAtIsNull(group.getId())).thenReturn(Optional.of(group)); return group;
        });
        when(products.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        String request=body.replace("\"title\":", "\"submissionKey\":\""+key+"\",\"title\":");
        var first=mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated()).andReturn();
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated()).andExpect(header().string("Location",first.getResponse().getHeader("Location")));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request.replace("\"title\":\"title\"","\"title\":\"changed\"")))
            .andExpect(status().isConflict());
        verify(groups,times(1)).save(any()); verify(products,times(1)).saveAll(anyList());
        var ordered=inOrder(users,groups); ordered.verify(users).lockById(id); ordered.verify(groups).findByLeader_IdAndSubmissionKey(id,key);
    }
    @Test void unconfiguredMemberCannotCreateAndSessionProviderIsAccurate() throws Exception {
        User user=new User(null,"suggested",null,UserStatus.ACTIVE); ReflectionTestUtils.setField(user,"id",id);
        when(users.findById(id)).thenReturn(Optional.of(user));
        for(String provider:List.of("kakao","naver")) {
            mvc.perform(get("/api/auth/me").session(session(provider))).andExpect(jsonPath("$.loginProvider").value(provider))
                .andExpect(jsonPath("$.user.nicknameConfigured").value(false));
            mvc.perform(post("/api/group-buys").session(session(provider)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        }
        verify(groups,never()).save(any());
    }
    @Test void firstKakaoAndNaverCallbacksPreserveReturnToAndRequireNickname() throws Exception {
        User user=new User(null,"suggested",null,UserStatus.ACTIVE); ReflectionTestUtils.setField(user,"id",id);
        when(users.findById(id)).thenReturn(Optional.of(user));
        when(tokens.getTokenResponse(any())).thenReturn(org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse
            .withToken("test-only-token").tokenType(org.springframework.security.oauth2.core.OAuth2AccessToken.TokenType.BEARER).expiresIn(60).build());
        when(kakaoUsers.loadUser(any())).thenReturn(new MemberPrincipal(id,"suggested"));
        for(String provider:List.of("kakao","naver")) {
            var start=mvc.perform(get("/oauth2/authorization/"+provider).param("returnTo","/group-buys/new")).andReturn();
            var session=(MockHttpSession)start.getRequest().getSession(false);
            var authorization=(org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest)session.getAttribute("org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository.AUTHORIZATION_REQUEST");
            mvc.perform(get("/login/oauth2/code/"+provider).session(session).param("code","test-only-code").param("state",authorization.getState()))
                .andExpect(redirectedUrl("http://localhost:3000/auth/setup-nickname?returnTo=%2Fgroup-buys%2Fnew"));
        }
    }
    @Test void publicDetailReturnsStoredProducts() throws Exception {
        UUID groupId=UUID.randomUUID(); User user=member(UserStatus.ACTIVE);
        GroupBuy group=new GroupBuy("stored title","stored description",user,GroupBuyStatus.RECRUITING,
            java.time.Instant.parse("2099-01-01T00:00:00Z"),java.time.Instant.parse("2099-02-01T00:00:00Z"),GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group,"id",groupId);
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(groupId)).thenReturn(List.of(
            new Product(group,"stored product",null,new java.math.BigDecimal("12.50"),3,null)));
        mvc.perform(get("/api/group-buys/"+groupId)).andExpect(status().isOk())
            .andExpect(jsonPath("$.groupBuy.id").value(groupId.toString()))
            .andExpect(jsonPath("$.products[0].name").value("stored product"))
            .andExpect(jsonPath("$.products[0].unitPrice").value(12.5));
    }
    @Test void unverifiedPrincipalAndInactiveMemberCannotCreate() throws Exception {
        mvc.perform(post("/api/group-buys").with(user(id.toString())).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        for (UserStatus status : List.of(UserStatus.SUSPENDED,UserStatus.DELETED,UserStatus.PENDING)) {
            when(users.findById(id)).thenReturn(Optional.of(member(status)));
            mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        }
        verifyNoInteractions(groups,products);
    }
    @Test void unauthenticatedAndMissingCsrfCannotWrite() throws Exception {
        mvc.perform(post("/api/group-buys").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/group-buys").session(session()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session())).andExpect(status().isForbidden());
        verifyNoInteractions(groups,products);
    }
    @Test void logoutInvalidatesSession() throws Exception {
        MockHttpSession session = session();
        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(jsonPath("$.authenticated").value(false));
    }
    @Test void browserIssuedCsrfTokenWorksAndRotatesAfterLogout() throws Exception {
        MockHttpSession session = session();
        var tokenResult = mvc.perform(get("/api/auth/csrf").session(session)).andReturn();
        String json = tokenResult.getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(json,"$.token");
        String header = com.jayway.jsonpath.JsonPath.read(json,"$.headerName");
        mvc.perform(post("/api/auth/logout").session(session).header(header,token)).andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
        mvc.perform(post("/api/auth/logout").header(header,token)).andExpect(status().isForbidden());
    }
    @Test void corsIsRestrictedAndCredentialsAreAllowed() throws Exception {
        mvc.perform(options("/api/group-buys").header("Origin","http://localhost:3000")
            .header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","X-CSRF-TOKEN,Content-Type"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:3000"))
            .andExpect(header().string("Access-Control-Allow-Credentials","true"));
        mvc.perform(options("/api/group-buys").header("Origin","https://untrusted.invalid")
            .header("Access-Control-Request-Method","POST")).andExpect(status().isForbidden());
    }
    @Test void oauthStartUsesKakaoAndStateAndFixedCallback() throws Exception {
        var result = mvc.perform(get("/oauth2/authorization/kakao")).andExpect(status().is3xxRedirection()).andReturn();
        String location = result.getResponse().getRedirectedUrl();
        assertTrue(location.startsWith("https://kauth.kakao.com/oauth/authorize?"));
        assertTrue(location.contains("state="));
        assertTrue(location.contains("redirect_uri=http://localhost:8080/login/oauth2/code/kakao"));
        assertFalse(location.contains("test-secret"));
        var registration = registrations.findByRegistrationId("kakao");
        assertEquals("client_secret_post",registration.getClientAuthenticationMethod().getValue());
        assertTrue(registration.getScopes() == null || registration.getScopes().isEmpty());
        assertEquals("id",registration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName());
    }
    @Test void naverRegistrationUsesConfiguredCallbackAndState() throws Exception {
        var registration = registrations.findByRegistrationId("naver");
        assertNotNull(registration);
        assertEquals("http://localhost:8080/login/oauth2/code/naver",registration.getRedirectUri());
        assertEquals("response",registration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName());
        var start = mvc.perform(get("/oauth2/authorization/naver").param("returnTo","//evil.invalid"))
            .andExpect(status().is3xxRedirection()).andReturn();
        assertTrue(start.getResponse().getRedirectedUrl().startsWith("https://nid.naver.com/oauth2.0/authorize?"));
        assertTrue(start.getResponse().getRedirectedUrl().contains("redirect_uri=http://localhost:8080/login/oauth2/code/naver"));
    }
    @Test void mockedOAuthCallbackCreatesSessionAndRotatesCsrf() throws Exception {
        var start = mvc.perform(get("/oauth2/authorization/kakao").param("returnTo","/mypage")).andReturn();
        MockHttpSession session = (MockHttpSession) start.getRequest().getSession(false);
        var authorization = (org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest)
            session.getAttribute("org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository.AUTHORIZATION_REQUEST");
        assertNotNull(authorization);
        String oldCsrfJson = mvc.perform(get("/api/auth/csrf").session(session)).andReturn().getResponse().getContentAsString();
        String oldCsrf = com.jayway.jsonpath.JsonPath.read(oldCsrfJson,"$.token");
        String oldSessionId = session.getId();
        when(tokens.getTokenResponse(any())).thenReturn(org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse
            .withToken("test-only-token").tokenType(org.springframework.security.oauth2.core.OAuth2AccessToken.TokenType.BEARER)
            .expiresIn(60).build());
        when(kakaoUsers.loadUser(any())).thenReturn(new MemberPrincipal(id,"member"));
        when(users.findById(id)).thenReturn(Optional.of(member(UserStatus.ACTIVE)));
        var callback = mvc.perform(get("/login/oauth2/code/kakao").session(session)
            .param("code","test-only-code").param("state",authorization.getState()))
            .andExpect(redirectedUrl("http://localhost:3000/mypage")).andReturn();
        MockHttpSession loggedIn = (MockHttpSession) callback.getRequest().getSession(false);
        assertNotEquals(oldSessionId,loggedIn.getId());
        mvc.perform(get("/api/auth/me").session(loggedIn)).andExpect(jsonPath("$.user.id").value(id.toString()));
        mvc.perform(post("/api/auth/logout").session(loggedIn).header("X-CSRF-TOKEN",oldCsrf))
            .andExpect(status().isForbidden());
        verify(tokens).getTokenResponse(any()); verify(kakaoUsers).loadUser(any());
    }
    @Test void callbackWithoutSavedStateFailsSafely() throws Exception {
        mvc.perform(get("/login/oauth2/code/kakao").param("code","invalid").param("state","invalid"))
            .andExpect(redirectedUrl("http://localhost:3000/auth/login?login=failed"));
        verifyNoInteractions(kakaoUsers,users);
    }
    @Test void existingPublicEndpointsRemainPublic() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        when(groups.findById(any())).thenReturn(Optional.empty());
        mvc.perform(get("/api/group-buys/"+UUID.randomUUID())).andExpect(status().isNotFound());
    }
}
