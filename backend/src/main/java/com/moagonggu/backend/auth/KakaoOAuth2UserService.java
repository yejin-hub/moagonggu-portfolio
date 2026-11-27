package com.moagonggu.backend.auth;

import org.springframework.security.oauth2.client.userinfo.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import com.moagonggu.backend.domain.enums.SocialProvider;

@Service
public class KakaoOAuth2UserService extends DefaultOAuth2UserService {
    private final KakaoAccountService accounts;
    public KakaoOAuth2UserService(KakaoAccountService accounts) { this.accounts = accounts; }

    @Override public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        String registrationId = request.getClientRegistration().getRegistrationId();
        SocialProvider provider = switch (registrationId) {
            case "kakao" -> SocialProvider.KAKAO;
            case "naver" -> SocialProvider.NAVER;
            default -> null;
        };
        if (provider == null)
            throw new OAuth2AuthenticationException(new OAuth2Error("unsupported_provider"));
        try {
            return accounts.authenticate(super.loadUser(request).getAttributes(), provider);
        } catch (OAuth2AuthenticationException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            // Never propagate DB/provider details or credentials into a browser redirect.
            throw new OAuth2AuthenticationException(new OAuth2Error("account_login_failed"));
        }
    }
}
