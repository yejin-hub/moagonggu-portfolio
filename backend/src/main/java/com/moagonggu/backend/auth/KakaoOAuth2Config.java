package com.moagonggu.backend.auth;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.util.StringUtils;
import java.util.ArrayList;
import java.util.List;

@Configuration
public class KakaoOAuth2Config {
    @Bean
    @Conditional(CredentialsPresent.class)
    ClientRegistrationRepository clientRegistrationRepository(Environment environment) {
        List<ClientRegistration> registrations = new ArrayList<>();
        String backendUrl = environment.getProperty("APP_BACKEND_URL", "http://localhost:8080").replaceAll("/$", "");
        if (hasCredentials(environment, "kakao")) {
            registrations.add(ClientRegistration.withRegistrationId("kakao")
                .clientId(environment.getRequiredProperty("moagonggu.oauth.kakao.client-id"))
                .clientSecret(environment.getRequiredProperty("moagonggu.oauth.kakao.client-secret"))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(backendUrl + "/login/oauth2/code/kakao")
                .authorizationUri("https://kauth.kakao.com/oauth/authorize")
                .tokenUri("https://kauth.kakao.com/oauth/token")
                .userInfoUri("https://kapi.kakao.com/v2/user/me")
                .userNameAttributeName("id")
                // No email/openid scope. Optional nickname consent can be declined.
                .clientName("Kakao").build());
        }
        if (hasCredentials(environment, "naver")) {
            registrations.add(ClientRegistration.withRegistrationId("naver")
                .clientId(environment.getRequiredProperty("moagonggu.oauth.naver.client-id"))
                .clientSecret(environment.getRequiredProperty("moagonggu.oauth.naver.client-secret"))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(backendUrl + "/login/oauth2/code/naver")
                .authorizationUri("https://nid.naver.com/oauth2.0/authorize")
                .tokenUri("https://nid.naver.com/oauth2.0/token")
                .userInfoUri("https://openapi.naver.com/v1/nid/me")
                .userNameAttributeName("response")
                .clientName("Naver").build());
        }
        return new InMemoryClientRegistrationRepository(registrations);
    }

    private static boolean hasCredentials(Environment environment, String provider) {
        return StringUtils.hasText(environment.getProperty("moagonggu.oauth." + provider + ".client-id"))
            && StringUtils.hasText(environment.getProperty("moagonggu.oauth." + provider + ".client-secret"));
    }

    static class CredentialsPresent implements Condition {
        @Override public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment env = context.getEnvironment();
            return hasCredentials(env, "kakao") || hasCredentials(env, "naver");
        }
    }
}
