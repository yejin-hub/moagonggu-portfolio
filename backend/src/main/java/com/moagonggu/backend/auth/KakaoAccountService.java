package com.moagonggu.backend.auth;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigInteger;
import java.util.Map;

@Service
public class KakaoAccountService {
    private final UserRepository users;
    private final SocialAccountRepository accounts;
    private final TransactionTemplate transaction;

    public KakaoAccountService(UserRepository users, SocialAccountRepository accounts, PlatformTransactionManager manager) {
        this.users = users;
        this.accounts = accounts;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public MemberPrincipal authenticate(Map<String, Object> attributes) {
        return authenticate(attributes, SocialProvider.KAKAO);
    }

    public MemberPrincipal authenticate(Map<String, Object> attributes, SocialProvider provider) {
        Map<?, ?> profile = profile(attributes, provider);
        String subject = subject(provider == SocialProvider.NAVER ? profile.get("id") : attributes.get("id"), provider);
        String nickname = nickname(profile);
        try {
            return transaction.execute(status -> accounts.findByProviderAndProviderUserId(provider, subject)
                .map(account -> principal(account.getUser()))
                .orElseGet(() -> {
                    User user = users.save(new User(null, nickname, null, UserStatus.ACTIVE));
                    // Flush both inserts in this transaction; a race rolls back the losing user as well.
                    accounts.saveAndFlush(new SocialAccount(user, provider, subject));
                    return principal(user);
                }));
        } catch (DataIntegrityViolationException conflict) {
            // Retry outside the rolled-back transaction. The DB UNIQUE constraint arbitrates first-login races.
            return transaction.execute(status -> accounts.findByProviderAndProviderUserId(provider, subject)
                .map(account -> principal(account.getUser()))
                .orElseThrow(() -> new OAuth2AuthenticationException(new OAuth2Error("account_link_failed"))));
        }
    }

    private static MemberPrincipal principal(User user) {
        if (user.getStatus() != UserStatus.ACTIVE)
            throw new OAuth2AuthenticationException(new OAuth2Error("account_unavailable"));
        return new MemberPrincipal(user.getId(), user.getDisplayName());
    }

    private static Map<?, ?> profile(Map<String, Object> attributes, SocialProvider provider) {
        if (provider == SocialProvider.NAVER) {
            Object response = attributes.get("response");
            if (response instanceof Map<?, ?> map) return map;
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"));
        }
        Object account = attributes.get("kakao_account");
        Object kakaoProfile = account instanceof Map<?, ?> map ? map.get("profile") : null;
        if (kakaoProfile instanceof Map<?, ?> map) return map;
        return attributes;
    }

    private static String subject(Object value, SocialProvider provider) {
        if (provider == SocialProvider.NAVER) {
            if (!(value instanceof String text) || !text.matches("[A-Za-z0-9_-]{1,255}"))
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"));
            return text;
        }
        String raw = String.valueOf(value);
        if (!raw.matches("[0-9]{1,255}") || new BigInteger(raw).signum() <= 0)
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"));
        return new BigInteger(raw).toString();
    }

    private static String nickname(Map<?, ?> profile) {
        Object name = profile.get("nickname");
        if (!(name instanceof String text) || text.isBlank()) return "모아공구 회원";
        String safe = text.strip().replaceAll("\\p{Cntrl}", "");
        if (safe.isBlank()) return "모아공구 회원";
        // Conservative Java/DB length bound without cutting a surrogate pair.
        return safe.length() <= 80 ? safe : safe.substring(0, Character.isHighSurrogate(safe.charAt(79)) ? 79 : 80);
    }
}
