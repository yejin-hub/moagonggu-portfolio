package com.moagonggu.backend.auth;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.mockito.ArgumentCaptor;

class EmailAccountServiceTests {
    UserRepository users;
    EmailMailSender mail;
    BCryptPasswordEncoder encoder;
    EmailAccountService service;
    final String password = "TEST_ONLY_PASSWORD_123";
    @BeforeEach void setup() {
        users = mock(UserRepository.class); mail = mock(EmailMailSender.class);
        encoder = new BCryptPasswordEncoder(4); service = new EmailAccountService(users, encoder, mail);
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User created = invocation.getArgument(0);
            ReflectionTestUtils.setField(created, "id", UUID.randomUUID());
            return created;
        });
    }
    User pending() {
        User user = new User("member@example.test", "회원별명", null, UserStatus.PENDING);
        user.setEmailPassword(encoder.encode(password));
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID()); return user;
    }
    @Test void signupImmediatelyActivatesWithoutClaimingEmailVerification() {
        service.register("Member@Example.test", password, password, "회원별명");
        var user = ArgumentCaptor.forClass(User.class); verify(users).saveAndFlush(user.capture());
        assertNotEquals(password, user.getValue().getPasswordHash());
        assertTrue(encoder.matches(password, user.getValue().getPasswordHash()));
        assertNull(user.getValue().getEmailVerifiedAt());
        assertNull(user.getValue().getVerificationHash());
        verifyNoInteractions(mail);
        assertTrue(user.getValue().isNicknameConfigured());
        assertEquals(UserStatus.ACTIVE, user.getValue().getStatus());
    }
    @Test void duplicateEmailIncludingSocialAccountNeverLinksOrSends() {
        when(users.existsByEmailIgnoreCase("member@example.test")).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> service.register("Member@Example.test", password, password, "회원별명"));
        verify(users, never()).saveAndFlush(any()); verify(mail, never()).send(any(), any());
    }
    @Test void mismatchWeakPasswordAndInvalidNicknamesFail() {
        assertThrows(ResponseStatusException.class, () -> service.register("test@example.test", password, "different", "회원별명"));
        assertThrows(ResponseStatusException.class, () -> service.register("test@example.test", "short", "short", "회원별명"));
        for (String name : List.of("x", " 닉네임", "닉 네임", "<script>", "a".repeat(21)))
            assertThrows(ResponseStatusException.class, () -> EmailAccountService.nickname(name));
        String longBytes = "가".repeat(25);
        assertThrows(ResponseStatusException.class, () -> service.register("test@example.test", longBytes, longBytes, "회원별명"));
        verify(users, never()).saveAndFlush(any());
    }
    @Test void unverifiedInactiveUnknownAndWrongPasswordCannotLogin() {
        User user = pending();
        when(users.findByEmailIgnoreCaseAndPasswordHashIsNotNull("member@example.test")).thenReturn(Optional.of(user));
        assertThrows(ResponseStatusException.class, () -> service.login("member@example.test", password));
        user.verifyEmail(Instant.now());
        assertThrows(ResponseStatusException.class, () -> service.login("member@example.test", "wrong"));
        for (UserStatus status : List.of(UserStatus.PENDING, UserStatus.SUSPENDED, UserStatus.DELETED)) {
            ReflectionTestUtils.setField(user, "status", status);
            assertThrows(ResponseStatusException.class, () -> service.login("member@example.test", password));
        }
        assertThrows(ResponseStatusException.class, () -> service.login("unknown@example.test", password));
    }
    @Test void verifiedAccountLogsInWithInternalIdentityOnly() {
        User user = pending(); user.verifyEmail(Instant.now());
        when(users.findByEmailIgnoreCaseAndPasswordHashIsNotNull("member@example.test")).thenReturn(Optional.of(user));
        var principal = service.login("Member@Example.test", password);
        assertEquals(user.getId(), principal.userId());
        assertNull(new EmailAuthenticationToken(principal).getCredentials());
    }
    @Test void tokenExpiresIsSingleUseAndCannotActivateSuspendedUser() {
        User user = pending(); String token = "a".repeat(43); String hash = EmailAccountService.hash(token);
        when(users.lockByVerificationHash(hash)).thenAnswer(i -> hash.equals(user.getVerificationHash()) ? Optional.of(user) : Optional.empty());
        user.issueVerification(hash, Instant.now().minusSeconds(1));
        assertThrows(ResponseStatusException.class, () -> service.verify(token));
        user.issueVerification(hash, Instant.now().plusSeconds(100));
        ReflectionTestUtils.setField(user, "status", UserStatus.SUSPENDED);
        assertThrows(ResponseStatusException.class, () -> service.verify(token));
        ReflectionTestUtils.setField(user, "status", UserStatus.PENDING);
        service.verify(token);
        assertEquals(UserStatus.ACTIVE, user.getStatus()); assertNotNull(user.getEmailVerifiedAt());
        assertNull(user.getVerificationHash());
        assertThrows(ResponseStatusException.class, () -> service.verify(token));
        assertThrows(ResponseStatusException.class, () -> service.verify("invalid"));
    }
    @Test void resendRotatesTokenAndIgnoresUnknownOrActiveAccounts() {
        User user = pending(); user.issueVerification("old", Instant.now().plusSeconds(100));
        when(users.lockByEmail("member@example.test")).thenReturn(Optional.of(user));
        service.resend("Member@Example.test"); assertNotEquals("old", user.getVerificationHash());
        verify(mail).send(eq("member@example.test"), any());
        user.verifyEmail(Instant.now()); service.resend("member@example.test"); service.resend("unknown@example.test");
        verify(mail, times(1)).send(any(), any());
    }
    @Test void missingSmtpDoesNotPreventSignupAndLimiterBoundsRequests() {
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE)).when(mail).requireConfigured();
        service.register("test@example.test", password, password, "member");
        verify(users).saveAndFlush(any());
        verifyNoInteractions(mail);
        var limiter = new AuthRequestLimiter(); limiter.check("key", 1);
        assertThrows(ResponseStatusException.class, () -> limiter.check("key", 1));
    }
    @Test void smtpDisabledOrFailingDoesNotAffectSignup() {
        var disabled = new EmailMailSender("", 587, "", "", "", "http://localhost:3000", false, true);
        assertThrows(ResponseStatusException.class, disabled::requireConfigured);
        assertThrows(ResponseStatusException.class, () -> disabled.send("test@example.test", "redacted"));
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE)).when(mail).send(any(), any());
        service.register("test@example.test", password, password, "member");
        verifyNoInteractions(mail);
    }
}
