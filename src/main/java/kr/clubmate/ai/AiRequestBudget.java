package kr.clubmate.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

/** Small bounded per-process request budget; a shared gateway is needed for multi-server limits. */
public final class AiRequestBudget {
    private final Map<String, Window> windows = new HashMap<>();
    public synchronized void check(String identity) {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(entry -> now - entry.getValue().since >= 60_000);
        Window window = windows.get(identity);
        if (window == null) {
            if (windows.size() >= 2048) throw limited();
            window = new Window(now); windows.put(identity, window);
        }
        if (++window.count > 10) throw limited();
    }
    private ResponseStatusException limited() { return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "요청이 많습니다. 잠시 후 다시 이용해 주세요."); }
    private static final class Window { final long since; int count; Window(long since) { this.since = since; } }
}
