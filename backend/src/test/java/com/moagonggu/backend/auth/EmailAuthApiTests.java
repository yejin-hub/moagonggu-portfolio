package com.moagonggu.backend.auth;
import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.MediaType;
import java.time.Instant;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({EmailAuthController.class, AuthController.class})
@Import({SecurityConfig.class, CurrentUserResolver.class, EmailAccountService.class, NicknameService.class, AuthRequestLimiter.class})
class EmailAuthApiTests {
    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;
    @MockitoBean UserRepository users;
    @MockitoBean EmailMailSender mail;
    UUID id;
    User user;
    @BeforeEach void setup() {
        id = UUID.randomUUID(); user = new User("member@example.test", "original", null, UserStatus.PENDING);
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmailPassword(passwords.encode("TEST_ONLY_PASSWORD_123")); user.verifyEmail(Instant.now());
        when(users.findByEmailIgnoreCaseAndPasswordHashIsNotNull("member@example.test")).thenReturn(Optional.of(user));
        when(users.findById(id)).thenReturn(Optional.of(user));
        when(users.lockById(id)).thenAnswer(i -> Optional.of(user));
        when(users.configureNickname(eq(id),any())).thenAnswer(i -> {
            if(user.isNicknameConfigured()) return 0;
            user.changeNickname(i.getArgument(1)); return 1;
        });
    }
    MockHttpSession session() {
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(id, "stale name"))));
        return session;
    }
    @Test void signupImmediatelyAuthenticatesWithoutSmtpAndRequiresCsrf() throws Exception {
        String body = "{\"email\":\"new@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\",\"confirmation\":\"TEST_ONLY_PASSWORD_123\",\"nickname\":\"newMember\"}";
        mvc.perform(post("/api/auth/email/signup").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        doThrow(new IllegalStateException("SMTP must not be used")).when(mail).requireConfigured();
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User created = invocation.getArgument(0);
            ReflectionTestUtils.setField(created, "id", id);
            user = created;
            when(users.findById(id)).thenReturn(Optional.of(created));
            when(users.findByEmailIgnoreCaseAndPasswordHashIsNotNull("new@example.test")).thenReturn(Optional.of(created));
            return created;
        });
        var session = new MockHttpSession(); String oldId = session.getId();
        mvc.perform(post("/api/auth/email/signup").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
        assertNotEquals(oldId, session.getId());
        assertEquals(UserStatus.ACTIVE, user.getStatus()); assertNull(user.getEmailVerifiedAt());
        assertTrue(passwords.matches("TEST_ONLY_PASSWORD_123", user.getPasswordHash())); verifyNoInteractions(mail);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(jsonPath("$.user.displayName").value("newMember"));
        mvc.perform(post("/api/me/nickname").session(session).contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"updated\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/email/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"new@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\"}")).andExpect(status().isNoContent());
    }
    @Test void concurrentDuplicateCannotCreateSession() throws Exception {
        when(users.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate", new org.hibernate.exception.ConstraintViolationException("redacted", new java.sql.SQLException("redacted", "23505"), "users_email_key")));
        var result = mvc.perform(post("/api/auth/email/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"race@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\",\"confirmation\":\"TEST_ONLY_PASSWORD_123\",\"nickname\":\"member\"}"))
            .andExpect(status().isConflict()).andReturn();
        var session = result.getRequest().getSession(false);
        assertTrue(session == null || session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY) == null);
    }
    @Test void otherIntegrityFailureDoesNotMasqueradeAsDuplicate() throws Exception {
        when(users.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("redacted"));
        var result = mvc.perform(post("/api/auth/email/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"storage@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\",\"confirmation\":\"TEST_ONLY_PASSWORD_123\",\"nickname\":\"member\"}"))
            .andExpect(status().isInternalServerError()).andReturn();
        verify(users).existsByEmailIgnoreCase("storage@example.test");
        verify(users).saveAndFlush(any());
        var session = result.getRequest().getSession(false);
        assertTrue(session == null || session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY) == null);
    }
    String loginBody() { return "{\"email\":\"member@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\"}"; }
    @Test void loginRequiresCsrfRotatesSessionAndUsesSharedLogout() throws Exception {
        mvc.perform(post("/api/auth/email/login").contentType(MediaType.APPLICATION_JSON).content(loginBody()))
            .andExpect(status().isForbidden());
        var session = new MockHttpSession(); String old = session.getId();
        var result = mvc.perform(post("/api/auth/email/login").session(session).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(loginBody())).andExpect(status().isNoContent()).andReturn();
        var loggedIn = (MockHttpSession) result.getRequest().getSession(false);
        assertNotEquals(old, loggedIn.getId());
        var context = (SecurityContext) loggedIn.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertInstanceOf(EmailAuthenticationToken.class, context.getAuthentication());
        assertNull(context.getAuthentication().getCredentials());
        mvc.perform(get("/api/auth/me").session(loggedIn)).andExpect(status().isOk())
            .andExpect(jsonPath("$.user.displayName").value("original"))
            .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
        mvc.perform(post("/api/auth/logout").session(loggedIn).with(csrf())).andExpect(status().isNoContent());
        assertTrue(loggedIn.isInvalid());
    }
    @Test void signupValidatesConfirmationAndDuplicateResponseIsGeneric() throws Exception {
        String body = "{\"email\":\"duplicate@example.test\",\"password\":\"TEST_ONLY_PASSWORD_123\",\"confirmation\":\"TEST_ONLY_PASSWORD_123\",\"nickname\":\"새별명\"}";
        when(users.existsByEmailIgnoreCase("duplicate@example.test")).thenReturn(true);
        mvc.perform(post("/api/auth/email/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.password").doesNotExist());
        verify(users, never()).saveAndFlush(any()); verify(mail, never()).send(any(), any());
        mvc.perform(post("/api/auth/email/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(body.replace("\"confirmation\":\"TEST_ONLY_PASSWORD_123\"", "\"confirmation\":\"wrong\"")))
            .andExpect(status().isBadRequest());
    }
    @Test void nicknameOnlyUpdatesCurrentUserAndRequiresCsrfAndAuthentication() throws Exception {
        String body = "{\"nickname\":\"새별명\",\"userId\":\"" + UUID.randomUUID() + "\"}";
        mvc.perform(post("/api/me/nickname").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/nickname").session(session()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/nickname").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()))
            .andExpect(jsonPath("$.nicknameConfigured").value(true));
        assertEquals("새별명", user.getDisplayName()); verify(users).findById(id);
        mvc.perform(get("/api/auth/me").session(session())).andExpect(jsonPath("$.user.displayName").value("새별명"));
        mvc.perform(post("/api/me/nickname").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict());
        assertEquals("새별명",user.getDisplayName());
    }
    @Test void socialMembersConfirmNicknameOnlyOnceAndSessionProviderSurvivesReads() throws Exception {
        for(String provider:List.of("kakao","naver")) {
            ReflectionTestUtils.setField(user,"nicknameConfigured",false);
            var principal=new MemberPrincipal(id,"suggested");
            var session=new MockHttpSession();
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(new org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken(principal,principal.getAuthorities(),provider)));
            mvc.perform(post("/api/me/nickname").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"confirmed\"}")).andExpect(status().isOk());
            mvc.perform(post("/api/me/nickname").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"changed\"}")).andExpect(status().isConflict());
            for(int read=0;read<2;read++) mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.loginProvider").value(provider)).andExpect(jsonPath("$.user.displayName").value("confirmed"));
        }
    }
    @Test void configuredEmailMemberCannotResetNicknameAndAnonymousProviderIsEmpty() throws Exception {
        user.changeNickname("configured");
        mvc.perform(post("/api/me/nickname").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nickname\":\"changed\"}")).andExpect(status().isConflict());
        mvc.perform(get("/api/auth/me").session(session())).andExpect(jsonPath("$.loginProvider").value("email"));
        mvc.perform(post("/api/auth/logout").session(session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me")).andExpect(jsonPath("$.loginProvider").isEmpty());
        assertEquals("configured",user.getDisplayName());
    }
    @Test void suspendedMemberCannotChangeNicknameAndInvalidNameRejected() throws Exception {
        mvc.perform(post("/api/me/nickname").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nickname\":\"공 백\"}")).andExpect(status().isBadRequest());
        ReflectionTestUtils.setField(user, "status", UserStatus.SUSPENDED);
        mvc.perform(post("/api/me/nickname").session(session()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"nickname\":\"새별명\"}")).andExpect(status().isForbidden());
        assertEquals("original", user.getDisplayName());
    }
    @Test void missingSmtpAndInvalidTokenFailSafely() throws Exception {
        doThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "메일 설정 필요"))
            .when(mail).requireConfigured();
        mvc.perform(post("/api/auth/email/resend").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"member@example.test\"}")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/auth/email/verify").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"invalid\"}")).andExpect(status().isBadRequest());
    }
}
