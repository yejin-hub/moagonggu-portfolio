package com.moagonggu.backend.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moagonggu.backend.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

class AuthEnvironmentConfigTests {
    @Test
    void corsUsesOnlyTheConfiguredFrontendOrigin() {
        var cors = new SecurityConfig("https://app.example.test/").corsConfigurationSource()
            .getCorsConfiguration(new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/auth/me"));
        assertEquals(java.util.List.of("https://app.example.test"), cors.getAllowedOrigins());
        assertEquals(Boolean.TRUE, cors.getAllowCredentials());
    }

    @Test
    void oauthCallbacksUseTheConfiguredBackendOrigin() {
        var env = new MockEnvironment()
            .withProperty("APP_BACKEND_URL", "https://api.example.test/")
            .withProperty("moagonggu.oauth.kakao.client-id", "test-id")
            .withProperty("moagonggu.oauth.kakao.client-secret", "test-secret");
        ClientRegistrationRepository registrations = new KakaoOAuth2Config().clientRegistrationRepository(env);
        assertEquals("https://api.example.test/login/oauth2/code/kakao",
            registrations.findByRegistrationId("kakao").getRedirectUri());
        assertNull(registrations.findByRegistrationId("naver"));
    }
}
