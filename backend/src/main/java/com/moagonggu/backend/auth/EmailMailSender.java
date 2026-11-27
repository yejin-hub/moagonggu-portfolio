package com.moagonggu.backend.auth;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Component
public class EmailMailSender {
    private final JavaMailSenderImpl sender = new JavaMailSenderImpl();
    private final String from;
    private final String frontend;
    private final boolean enabled;
    public EmailMailSender(@Value("${SMTP_HOST:}") String host, @Value("${SMTP_PORT:587}") int port,
        @Value("${SMTP_USERNAME:}") String username, @Value("${SMTP_PASSWORD:}") String password,
        @Value("${SMTP_FROM:}") String from, @Value("${APP_FRONTEND_URL:http://localhost:3000}") String frontend,
        @Value("${SMTP_ENABLED:false}") boolean enabled, @Value("${SMTP_STARTTLS:true}") boolean tls) {
        this.from = from; this.frontend = frontend.replaceAll("/$", "");
        this.enabled = enabled && !host.isBlank() && !from.isBlank() && !username.isBlank() && !password.isBlank();
        sender.setHost(host); sender.setPort(port); sender.setUsername(username); sender.setPassword(password);
        var props = sender.getJavaMailProperties(); props.setProperty("mail.smtp.auth", "true");
        props.setProperty("mail.smtp.starttls.enable", String.valueOf(tls));
        props.setProperty("mail.smtp.starttls.required", String.valueOf(tls));
        props.setProperty("mail.smtp.connectiontimeout", "5000"); props.setProperty("mail.smtp.timeout", "5000");
        props.setProperty("mail.smtp.writetimeout", "5000");
    }
    public void requireConfigured() {
        if (!enabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "이메일 발송 설정이 필요합니다.");
    }
    public void send(String email, String token) {
        requireConfigured();
        var message = new SimpleMailMessage(); message.setFrom(from); message.setTo(email);
        message.setSubject("모아공구 이메일 인증");
        message.setText("30분 안에 아래 페이지에서 이메일 인증을 완료해 주세요.\n"
            + frontend + "/auth/verify-email#token=" + token + "\n요청하지 않았다면 무시해 주세요.");
        try { sender.send(message); }
        catch (org.springframework.mail.MailException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "메일을 발송하지 못했습니다. 잠시 후 재시도해 주세요.");
        }
    }
}
