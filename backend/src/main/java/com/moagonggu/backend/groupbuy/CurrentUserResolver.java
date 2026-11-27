package com.moagonggu.backend.groupbuy;
import com.moagonggu.backend.domain.User;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import com.moagonggu.backend.auth.MemberPrincipal;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.UserRepository;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CurrentUserResolver {
    private final UserRepository users;
    public CurrentUserResolver(UserRepository users) { this.users = users; }
    public User requireConfigured(Authentication authentication) {
        User user = requireUser(authentication);
        if (!user.isNicknameConfigured()) throw new AccessDeniedException("Nickname setup required");
        return user;
    }

    @Transactional(readOnly = true)
    public User requireUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
            || !(authentication.getPrincipal() instanceof MemberPrincipal principal)
            || !(authentication instanceof com.moagonggu.backend.auth.EmailAuthenticationToken
                || (authentication instanceof OAuth2AuthenticationToken token
                    && ("kakao".equals(token.getAuthorizedClientRegistrationId())
                        || "naver".equals(token.getAuthorizedClientRegistrationId())))))
            throw new AccessDeniedException("Verified member authentication required");
        return users.findById(principal.userId()).filter(user -> user.getStatus() == UserStatus.ACTIVE)
            .orElseThrow(() -> new AccessDeniedException("Account unavailable"));
    }
}
