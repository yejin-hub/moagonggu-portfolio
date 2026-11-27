package com.moagonggu.backend.auth;
import org.springframework.security.authentication.AbstractAuthenticationToken;
/** Created only after server-side password and account-state verification. */
public final class EmailAuthenticationToken extends AbstractAuthenticationToken {
    private final MemberPrincipal principal;
    public EmailAuthenticationToken(MemberPrincipal principal) {
        super(principal.getAuthorities()); this.principal = principal; super.setAuthenticated(true);
    }
    @Override public MemberPrincipal getPrincipal() { return principal; }
    @Override public Object getCredentials() { return null; }
}
