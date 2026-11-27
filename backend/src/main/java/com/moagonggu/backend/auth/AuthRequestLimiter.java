package com.moagonggu.backend.auth;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.HashMap;
import java.util.Map;

/** Per-instance bounded fixed windows. Never trust client-supplied forwarding headers. */
@Component
public class AuthRequestLimiter {
    private record Window(long start, int count) {}
    private final Map<String, Window> windows = new HashMap<>();
    public synchronized void check(String key, int limit) {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(e -> now - e.getValue().start() >= 900_000);
        Window current = windows.get(key);
        if (current == null && windows.size() >= 20_000) limited();
        if (current != null && current.count() >= limit) limited();
        windows.put(key, new Window(current == null ? now : current.start(), current == null ? 1 : current.count() + 1));
    }
    private void limited() { throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "요청이 많습니다. 15분 후 다시 시도해 주세요."); }
}
