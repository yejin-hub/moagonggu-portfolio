package com.moagonggu.backend.auth;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NicknameService {
    private final CurrentUserResolver users;
    private final com.moagonggu.backend.repository.UserRepository repository;
    public NicknameService(CurrentUserResolver users, com.moagonggu.backend.repository.UserRepository repository) { this.users = users; this.repository = repository; }
    @Transactional
    public AuthController.Profile update(Authentication authentication, String nickname) {
        var user = users.requireUser(authentication);
        String name = EmailAccountService.nickname(nickname);
        if (user.isNicknameConfigured() || repository.configureNickname(user.getId(),name)!=1)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "닉네임은 최초 한 번만 설정할 수 있습니다.");
        return new AuthController.Profile(user.getId(), name, true);
    }
}
