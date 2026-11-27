package com.moagonggu.backend.auth;

import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

@RestController
public class AuthController {
    private final CurrentUserResolver users;
    public AuthController(CurrentUserResolver users) { this.users = users; }
    public record Profile(UUID id, String displayName, boolean nicknameConfigured) {}
    public record SessionResponse(boolean authenticated, Profile user, String loginProvider) {}
    public record CsrfResponse(String headerName, String token) {}
    public record AccountResponse(UUID id,String displayName,String email,String status,java.time.Instant joinedAt,boolean nicknameConfigured) {}
    @GetMapping("/api/me/account")
    public ResponseEntity<AccountResponse> account(Authentication authentication) {
        var user=users.requireUser(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new AccountResponse(user.getId(),user.getDisplayName(),user.getEmail(),user.getStatus().name(),user.getCreatedAt(),user.isNicknameConfigured()));
    }

    @GetMapping("/api/auth/me")
    public ResponseEntity<SessionResponse> me(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken)
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SessionResponse(false, null, null));
        var user = users.requireUser(authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new SessionResponse(true, new Profile(user.getId(), user.getDisplayName(), user.isNicknameConfigured()),
                authentication instanceof org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken oauth
                    ? oauth.getAuthorizedClientRegistrationId() : "email"));
    }
    @GetMapping("/api/auth/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }
    // With configured credentials the OAuth2 filter intercepts this path before MVC.
    @GetMapping("/oauth2/authorization/kakao")
    public ResponseEntity<Void> kakaoUnavailable() {
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kakao login is not configured");
    }
    @GetMapping("/oauth2/authorization/naver")
    public ResponseEntity<Void> naverUnavailable() {
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Naver login is not configured");
    }
}
