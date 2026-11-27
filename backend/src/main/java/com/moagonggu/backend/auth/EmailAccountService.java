package com.moagonggu.backend.auth;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.UserStatus;
import com.moagonggu.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

@Service
public class EmailAccountService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final EmailMailSender mail;
    private final String dummyHash;
    public EmailAccountService(UserRepository users, PasswordEncoder passwords, EmailMailSender mail) {
        this.users = users; this.passwords = passwords; this.mail = mail;
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }
    public static String normalize(String email) { return email.strip().toLowerCase(Locale.ROOT); }
    public static String nickname(String value) {
        if (value == null || !value.equals(value.strip()) || value.length() < 2 || value.length() > 20
            || !value.matches("[\\p{L}\\p{N}_-]+"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "닉네임은 공백 없이 문자·숫자·_·- 2~20자로 입력해 주세요.");
        return value;
    }
    public static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    @Transactional
    public MemberPrincipal register(String email, String password, String confirmation, String name) {
        nickname(name);
        if (!password.equals(confirmation) || password.length() < 10 || password.length() > 72
            || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호는 10~72바이트이며 확인 값과 일치해야 합니다.");
        String encoded = passwords.encode(password);
        // Never link to existing users, including social users with the same email.
        if (users.existsByEmailIgnoreCase(normalize(email)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "가입할 수 없는 이메일입니다. 기존 로그인 방법을 이용해 주세요.");
        User user = new User(normalize(email), name, null, UserStatus.ACTIVE);
        user.setEmailPassword(encoded); user.changeNickname(name);
        users.saveAndFlush(user);
        return new MemberPrincipal(user.getId(), user.getDisplayName());
    }
    private void issue(User user) {
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        user.issueVerification(hash(token), Instant.now().plusSeconds(1800));
        mail.send(user.getEmail(), token);
    }
    @Transactional
    public void resend(String email) {
        mail.requireConfigured();
        users.lockByEmail(normalize(email)).filter(u -> u.getPasswordHash() != null && u.getStatus() == UserStatus.PENDING)
            .ifPresent(this::issue);
    }
    @Transactional
    public void verify(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) invalidToken();
        User user = users.lockByVerificationHash(hash(token)).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.BAD_REQUEST, "인증 링크가 만료되었거나 유효하지 않습니다."));
        if (!user.canVerify(Instant.now())) invalidToken();
        user.verifyEmail(Instant.now());
    }
    private static void invalidToken() {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "인증 링크가 만료되었거나 유효하지 않습니다.");
    }
    @Transactional(readOnly = true)
    public MemberPrincipal login(String email, String password) {
        User user = users.findByEmailIgnoreCaseAndPasswordHashIsNotNull(normalize(email)).orElse(null);
        String stored = user != null && user.getPasswordHash() != null ? user.getPasswordHash() : dummyHash;
        boolean matches = passwords.matches(password, stored);
        if (!matches || user == null || user.getPasswordHash() == null || user.getStatus() != UserStatus.ACTIVE)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "이메일·비밀번호 및 계정 상태를 확인해 주세요.");
        return new MemberPrincipal(user.getId(), user.getDisplayName());
    }
}
