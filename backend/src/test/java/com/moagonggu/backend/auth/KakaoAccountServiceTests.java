package com.moagonggu.backend.auth;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.*;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class KakaoAccountServiceTests {
    UserRepository users = mock(UserRepository.class);
    SocialAccountRepository accounts = mock(SocialAccountRepository.class);
    PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    KakaoAccountService service;

    @BeforeEach void setup() {
        when(manager.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        service = new KakaoAccountService(users, accounts, manager);
    }
    User user(UserStatus status) {
        User user = new User(null, "member", null, status);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
    @Test void signupWithoutEmailOrNickname() {
        when(accounts.findByProviderAndProviderUserId(SocialProvider.KAKAO, "123")).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i -> {
            User user = i.getArgument(0); ReflectionTestUtils.setField(user,"id",UUID.randomUUID()); return user;
        });
        MemberPrincipal result = service.authenticate(Map.of("id", 123L));
        assertEquals("모아공구 회원",result.displayName());
        verify(users).save(argThat(u -> u.getEmail() == null && u.getStatus() == UserStatus.ACTIVE));
        verify(accounts).saveAndFlush(argThat(a -> a.getProvider() == SocialProvider.KAKAO && a.getProviderUserId().equals("123")));
        verify(manager).commit(any());
    }
    @Test void naverUsesNestedResponseAndOptionalNickname() {
        when(accounts.findByProviderAndProviderUserId(SocialProvider.NAVER,"naver-abc_123")).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i -> {
            User user = i.getArgument(0); ReflectionTestUtils.setField(user,"id",UUID.randomUUID()); return user;
        });
        MemberPrincipal result = service.authenticate(Map.of("resultcode","00","response",Map.of(
            "id","naver-abc_123","email","ignored@example.invalid")),SocialProvider.NAVER);
        assertEquals("모아공구 회원",result.displayName());
        verify(users).save(argThat(user -> user.getEmail() == null));
        verify(accounts).saveAndFlush(argThat(account -> account.getProvider() == SocialProvider.NAVER
            && account.getProviderUserId().equals("naver-abc_123")));
    }
    @Test void sameProviderSubjectRemainsSeparateAcrossSocialProviders() {
        when(accounts.findByProviderAndProviderUserId(SocialProvider.KAKAO,"123")).thenReturn(Optional.empty());
        when(accounts.findByProviderAndProviderUserId(SocialProvider.NAVER,"123")).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i -> {
            User user = i.getArgument(0); ReflectionTestUtils.setField(user,"id",UUID.randomUUID()); return user;
        });
        service.authenticate(Map.of("id",123L),SocialProvider.KAKAO);
        service.authenticate(Map.of("response",Map.of("id","123")),SocialProvider.NAVER);
        verify(accounts).saveAndFlush(argThat(account -> account.getProvider() == SocialProvider.KAKAO));
        verify(accounts).saveAndFlush(argThat(account -> account.getProvider() == SocialProvider.NAVER));
    }
    @Test void invalidNaverResponseNeverWrites() {
        for (Map<String, Object> attributes : List.of(
            Map.<String,Object>of("response",Map.of("email","member@example.invalid")),
            Map.<String,Object>of("response",Map.of("id","")),
            Map.<String,Object>of("response",Map.of("id","contains spaces")))) {
            assertThrows(OAuth2AuthenticationException.class,() -> service.authenticate(attributes,SocialProvider.NAVER));
        }
        verifyNoInteractions(users,accounts);
    }
    @Test void reloginReusesInternalId() {
        User user = user(UserStatus.ACTIVE);
        when(accounts.findByProviderAndProviderUserId(SocialProvider.KAKAO,"123"))
            .thenReturn(Optional.of(new SocialAccount(user,SocialProvider.KAKAO,"123")));
        assertEquals(user.getId(),service.authenticate(Map.of("id",123L)).userId());
        verifyNoInteractions(users); verify(accounts,never()).saveAndFlush(any());
    }
    @Test void inactiveMembersCannotLogin() {
        for (UserStatus status : List.of(UserStatus.PENDING,UserStatus.SUSPENDED,UserStatus.DELETED)) {
            when(accounts.findByProviderAndProviderUserId(SocialProvider.KAKAO,"123"))
                .thenReturn(Optional.of(new SocialAccount(user(status),SocialProvider.KAKAO,"123")));
            assertThrows(OAuth2AuthenticationException.class,() -> service.authenticate(Map.of("id",123L)));
        }
        verifyNoInteractions(users);
    }
    @Test void concurrentSignupRetriesAfterRollback() {
        User winner = user(UserStatus.ACTIVE);
        when(accounts.findByProviderAndProviderUserId(SocialProvider.KAKAO,"123"))
            .thenReturn(Optional.empty(),Optional.of(new SocialAccount(winner,SocialProvider.KAKAO,"123")));
        when(users.save(any())).thenReturn(user(UserStatus.ACTIVE));
        when(accounts.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("unique"));
        assertEquals(winner.getId(),service.authenticate(Map.of("id",123L)).userId());
        verify(manager).rollback(any()); verify(manager).commit(any());
        verify(manager,times(2)).getTransaction(argThat(d -> d.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
    }
    @Test void invalidProviderSubjectNeverWrites() {
        for (String id : List.of("null","-1","0","1.5","malicious"))
            assertThrows(OAuth2AuthenticationException.class,() -> service.authenticate(Map.of("id",id)));
        verifyNoInteractions(users,accounts);
    }
    @Test void nicknameIsBoundedAndEmailNotCopied() {
        when(accounts.findByProviderAndProviderUserId(any(),any())).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i -> {
            User user = i.getArgument(0); ReflectionTestUtils.setField(user,"id",UUID.randomUUID()); return user;
        });
        MemberPrincipal principal = service.authenticate(Map.of("id",123L,"kakao_account",Map.of(
            "email","ignored@example.invalid","profile",Map.of("nickname","x".repeat(100)))));
        assertEquals(80,principal.displayName().length());
        verify(users).save(argThat(u -> u.getEmail()==null));
    }
}
