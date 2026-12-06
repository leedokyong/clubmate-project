package kr.clubmate.ai;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;

/** Server-only credentials, bounded calls, JSON output; no model tools or automated actions. */
@Component
public class GeminiGateway {
    private final String key;
    private final String model;
    private final URI endpoint;
    private final HttpClient client;
    private final Semaphore slots = new Semaphore(3);
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GeminiGateway.class);
    public static final JsonMapper JSON = JsonMapper.builder().build();

    @org.springframework.beans.factory.annotation.Autowired
    public GeminiGateway(Environment environment) {
        this(environment.getProperty("clubmate.gemini-api-key", ""),
                environment.getProperty("clubmate.gemini-model", "gemini-3.8-flash"),
                URI.create("https://generativelanguage.googleapis.com/v1beta/models/"),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NEVER).build());
    }

    /** 테스트에서 가짜 서버 주소를 넣을 때 씁니다. */
    public GeminiGateway(String key, String model, URI base, HttpClient client) {
        this.key = key.strip(); this.model = model;
        if (!model.matches("gemini-[A-Za-z0-9._-]{1,80}")) throw new IllegalArgumentException("GEMINI_MODEL 값을 확인해 주세요.");
        this.endpoint = URI.create(base.toString().replaceAll("/+$", "") + "/" + model + ":generateContent"); this.client = client;
    }

    public boolean configured() { return !key.isBlank(); }
    public String model() { return model; }

    public Map<String, Object> generate(String instructions, Map<String, Object> data, Map<String, Object> schema) {
        if (!configured() || !slots.tryAcquire()) throw new Unavailable();
        try {
            Map<String, Object> request = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", instructions))),
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", JSON.writeValueAsString(data))))),
                    "generationConfig", Map.of("responseMimeType", "application/json", "responseJsonSchema", schema,
                            "maxOutputTokens", 8192, "temperature", 0.2));  // Gemini 3 계열은 생각(thinking) 토큰도 이 한도에 포함됩니다.
            HttpRequest http = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(20))
                    .header("x-goog-api-key", key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(request), StandardCharsets.UTF_8)).build();
            HttpResponse<String> response = client.send(http, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) { log.warn("Gemini 호출 실패: HTTP {} (400·403=API 키나 모델명 확인, 429=사용량 초과)", response.statusCode()); throw new Unavailable(); }
            if (response.body().length() > 100_000) throw new Unavailable();
            Map<String, Object> root = object(JSON.readValue(response.body(), Map.class));
            List<?> candidates = list(root.get("candidates"));
            if (candidates.isEmpty()) throw new Unavailable();
            Map<String, Object> candidate = object(candidates.getFirst());
            if (!"STOP".equals(candidate.get("finishReason"))) { log.warn("Gemini 응답이 완료되지 않음: {}", candidate.get("finishReason")); throw new Unavailable(); }
            StringBuilder text = new StringBuilder();
            for (Object part : list(object(candidate.get("content")).get("parts"))) {
                Map<String, Object> p = object(part);
                if (!Boolean.TRUE.equals(p.get("thought")) && p.get("text") instanceof String value) text.append(value);
            }
            if (text.isEmpty() || text.length() > 16_000) throw new Unavailable();
            return object(JSON.readValue(text.toString(), Map.class));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt(); throw new Unavailable();
        } catch (Exception failed) {
            // Provider response bodies and credentials never reach clients or logs.
            throw new Unavailable();
        } finally { slots.release(); }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?>)) throw new Unavailable();
        return (Map<String, Object>) value;
    }
    static List<?> list(Object value) { if (!(value instanceof List<?> list)) throw new Unavailable(); return list; }
    public static final class Unavailable extends RuntimeException {}
}
