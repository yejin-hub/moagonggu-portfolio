package com.moagonggu.backend.auth;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;
import java.io.Serializable;
import java.util.*;

/** Only server-resolved internal identity is retained in the authenticated principal. */
public record MemberPrincipal(UUID userId, String displayName) implements OAuth2User, Serializable {
    public MemberPrincipal { Objects.requireNonNull(userId); Objects.requireNonNull(displayName); }
    @Override public String getName() { return userId.toString(); }
    @Override public Map<String, Object> getAttributes() {
        return Map.of("userId", userId.toString(), "displayName", displayName);
    }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
