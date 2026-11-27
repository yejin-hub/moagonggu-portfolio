package com.moagonggu.backend.auth;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.dao.DataIntegrityViolationException;

@RestController
public class EmailAuthController {
    private final EmailAccountService accounts;
    private final AuthRequestLimiter limiter;
    private final NicknameService nicknames;
    public EmailAuthController(EmailAccountService accounts, AuthRequestLimiter limiter, NicknameService nicknames) {
        this.accounts = accounts; this.limiter = limiter; this.nicknames = nicknames;
    }
    public record Signup(@NotBlank @Email @Size(max=320) String email,
        @NotNull @Size(min=10,max=72) String password, @NotNull @Size(max=72) String confirmation,
        @NotBlank @Size(min=2,max=20) String nickname) {
        @Override public String toString() { return "Signup[redacted]"; }
    }
    public record Login(@NotBlank @Email @Size(max=320) String email, @NotNull @Size(max=72) String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record EmailRequest(@NotBlank @Email @Size(max=320) String email) {}
    public record VerifyRequest(@NotBlank @Size(max=100) String token) {
        @Override public String toString() { return "VerifyRequest[redacted]"; }
    }
    public record NicknameRequest(@NotBlank @Size(min=2,max=20) String nickname) {}
    public record Message(String message) {}
    private void limit(HttpServletRequest request, String email, String action, int max) {
        limiter.check("ip:" + request.getRemoteAddr(), 60);
        limiter.check(action + ":" + EmailAccountService.hash(EmailAccountService.normalize(email)), max);
    }
    private ResponseEntity<Message> accepted() {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(new Message(
            "가입 가능한 주소라면 인증 메일이 발송됩니다. 메일함을 확인하거나 재발송을 요청해 주세요. 기존 계정은 기존 로그인 방법을 이용해 주세요."));
    }
    @PostMapping("/api/auth/email/signup")
    public ResponseEntity<Void> signup(@Valid @RequestBody Signup body, HttpServletRequest request, HttpServletResponse response) {
        limit(request, body.email(), "mail", 5);
        MemberPrincipal principal;
        try { principal = accounts.register(body.email(), body.password(), body.confirmation(), body.nickname()); }
        catch (DataIntegrityViolationException failure) {
            // Do not log exception messages or SQL bind values: they may contain credentials.
            org.hibernate.exception.ConstraintViolationException constraint = null;
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                    constraint = violation; break;
                }
            }
            String state = constraint == null ? null : constraint.getSQLState();
            String name = constraint == null ? null : constraint.getConstraintName();
            boolean emailDuplicate = "23505".equals(state)
                && ("users_email_key".equals(name) || "uk_users_email_credentials".equals(name));
            org.slf4j.LoggerFactory.getLogger(EmailAuthController.class).warn(
                "Email signup persistence failed: category={}, sqlState={}",
                emailDuplicate ? "EMAIL_UNIQUE" : "OTHER_INTEGRITY", state);
            if (!emailDuplicate) throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR, "회원가입을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT,
                "가입할 수 없는 이메일입니다. 기존 로그인 방법을 이용해 주세요.");
        }
        return authenticate(principal, request, response);
    }
    @PostMapping("/api/auth/email/resend")
    public ResponseEntity<Message> resend(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        limit(request, body.email(), "mail", 5); accounts.resend(body.email()); return accepted();
    }
    @PostMapping("/api/auth/email/verify")
    public ResponseEntity<Message> verify(@Valid @RequestBody VerifyRequest body, HttpServletRequest request) {
        limiter.check("ip:" + request.getRemoteAddr(), 60); accounts.verify(body.token());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Message("이메일 인증이 완료되었습니다. 로그인해 주세요."));
    }
    @PostMapping("/api/auth/email/login")
    public ResponseEntity<Void> login(@Valid @RequestBody Login body, HttpServletRequest request, HttpServletResponse response) {
        limit(request, body.email(), "login", 15);
        return authenticate(accounts.login(body.email(), body.password()), request, response);
    }
    private ResponseEntity<Void> authenticate(MemberPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        var authentication = new EmailAuthenticationToken(principal);
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication, request, response);
        new CsrfAuthenticationStrategy(new HttpSessionCsrfTokenRepository()).onAuthentication(authentication, request, response);
        var context = SecurityContextHolder.createEmptyContext(); context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @PostMapping("/api/me/nickname")
    public AuthController.Profile nickname(@Valid @RequestBody NicknameRequest body, Authentication authentication, HttpServletRequest request) {
        limiter.check("nickname:" + request.getRemoteAddr(), 30);
        return nicknames.update(authentication, body.nickname());
    }
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Message> failure(org.springframework.web.server.ResponseStatusException error) {
        var builder = ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore());
        if (error.getStatusCode().value() == 429) builder.header("Retry-After", "900");
        return builder.body(new Message(error.getReason()));
    }
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<Message> invalid() {
        return ResponseEntity.badRequest().body(new Message("이메일, 비밀번호와 닉네임 입력 형식을 확인해 주세요."));
    }
}
