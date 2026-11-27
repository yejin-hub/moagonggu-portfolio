package com.moagonggu.backend.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

public class OAuth2ReturnToResolver implements OAuth2AuthorizationRequestResolver {
    static final String SESSION_ATTRIBUTE = OAuth2ReturnToResolver.class.getName() + ".returnTo";
    private final DefaultOAuth2AuthorizationRequestResolver delegate;
    private final ClientRegistrationRepository registrations;

    public OAuth2ReturnToResolver(ClientRegistrationRepository registrations) {
        this.registrations = registrations;
        delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return rememberReturnTo(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        if (registrationId != null && registrations.findByRegistrationId(registrationId) == null) return null;
        return rememberReturnTo(request, delegate.resolve(request, registrationId));
    }

    private OAuth2AuthorizationRequest rememberReturnTo(
            HttpServletRequest request, OAuth2AuthorizationRequest authorizationRequest) {
        if (authorizationRequest == null) return null;

        String returnTo = request.getParameter("returnTo");
        if (isSafePath(returnTo)) request.getSession(true).setAttribute(SESSION_ATTRIBUTE, returnTo);
        return authorizationRequest;
    }

    public static String consumeReturnTo(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null) return "/";
        Object target = session.getAttribute(SESSION_ATTRIBUTE);
        session.removeAttribute(SESSION_ATTRIBUTE);
        return target instanceof String path && isSafePath(path) ? path : "/";
    }

    private static boolean isSafePath(String path) {
        return path != null && path.startsWith("/") && !path.startsWith("//")
            && !path.contains("\\") && path.chars().noneMatch(Character::isISOControl);
    }
}
