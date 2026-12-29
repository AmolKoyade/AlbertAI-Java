package com.albertai.service;

import com.albertai.model.ChatMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

@Service
public class GroqService {
    private static final String API_URL = "https://api.groq.com/openai/v1/chat/completions";
    public static final String TEXT_MODEL = "openai/gpt-oss-120b";
    public static final List<String> VISION_MODELS = List.of("qwen/qwen3.8-27b", "qwen/qwen3.6-27b");
    public static final int API_CONTEXT_LIMIT = 80;
    public static final int MAX_HISTORY_CHARS = 80000;
    public static final String ERROR_PLACEHOLDER = "Sorry, I ran into an issue. Please try again.";
    public static final String SYSTEM_PROMPT = "You are Albert AI, a helpful assistant. You receive the conversation " +
            "history with each request. When the user asks about something they said " +
            "earlier in this chat (such as their first question), answer from the " +
            "actual history and quote or refer to their earlier message accurately. " +
            "If it is genuinely not in the provided history, say so.";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    @Value("${app.groq.api-key:}")
    private String apiKey;

    public String getApiKey() {
        if (apiKey != null && !apiKey.isBlank()) return apiKey.trim();
        String env = System.getenv("GROQ_API_KEY");
        return env == null ? "" : env.trim();
    }

    public boolean hasApiKey() { return !getApiKey().isBlank(); }

    public List<Map<String, Object>> buildTextHistory(List<ChatMessage> messages) {
        List<Map<String, Object>> cleaned = new ArrayList<>();
        for (ChatMessage msg : messages) {
            if (msg == null) continue;
            String role = msg.getRole();
            String content = msg.getContent() == null ? "" : msg.getContent().trim();
            if (!("user".equals(role) || "assistant".equals(role))) continue;
            if (content.isEmpty() || ERROR_PLACEHOLDER.equals(content)) continue;
            if ("image".equals(msg.getKind()) && content.isEmpty()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("role", role);
            m.put("content", content);
            cleaned.add(m);
        }
        int start = Math.max(0, cleaned.size() - API_CONTEXT_LIMIT);
        cleaned = new ArrayList<>(cleaned.subList(start, cleaned.size()));

        int total = cleaned.stream().mapToInt(m -> String.valueOf(m.get("content")).length()).sum();
        while (cleaned.size() > 2 && total > MAX_HISTORY_CHARS) {
            Map<String, Object> removed = cleaned.remove(0);
            total -= String.valueOf(removed.get("content")).length();
        }

        List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Object> sys = new LinkedHashMap<>();
        sys.put("role", "system");
        sys.put("content", SYSTEM_PROMPT);
        result.add(sys);
        result.addAll(cleaned);
        return result;
    }

    public String streamCompletion(String model, List<Map<String, Object>> messages, Consumer<String> onDelta) throws Exception {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.put("stream", true);
        body.put("max_completion_tokens", 4096);
        ArrayNode msgs = body.putArray("messages");
        for (Map<String, Object> msg : messages) {
            msgs.addPOJO(msg);
        }

        HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + getApiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();

        HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            String errBody = new String(resp.body().readAllBytes(), StandardCharsets.UTF_8);
            throw new RuntimeException("Groq API error " + resp.statusCode() + ": " + errBody);
        }

        StringBuilder full = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank() || !line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if ("[DONE]".equals(data)) break;
                try {
                    JsonNode node = mapper.readTree(data);
                    JsonNode choices = node.path("choices");
                    if (choices.isArray() && choices.size() > 0) {
                        JsonNode delta = choices.get(0).path("delta").path("content");
                        if (!delta.isMissingNode() && !delta.isNull()) {
                            String text = delta.asText();
                            if (text != null && !text.isEmpty()) {
                                full.append(text);
                                if (onDelta != null) onDelta.accept(text);
                            }
                        }
                    }
                } catch (Exception ignore) {
                    // ignore malformed SSE line
                }
            }
        }
        if (full.toString().isBlank()) throw new RuntimeException("Empty response from model");
        return full.toString();
    }

    public boolean isModelNotFound(Exception e) {
        String t = String.valueOf(e).toLowerCase(Locale.ROOT);
        return t.contains("model_not_found") || t.contains("does not exist") || t.contains("do not have access") || t.contains("404");
    }

    public boolean isImageRequest(String prompt) {
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("model", TEXT_MODEL);
            body.put("temperature", 0);
            body.put("max_completion_tokens", 80);
            ArrayNode msgs = body.putArray("messages");
            ObjectNode m = msgs.addObject();
            m.put("role", "user");
            m.put("content", "Does this message ask to generate, draw, create, or show an image?\nMessage: \"" + prompt + "\"\nReply with one word only: IMAGE or TEXT");
            HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + getApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                JsonNode root = mapper.readTree(resp.body());
                String answer = root.path("choices").get(0).path("message").path("content").asText("").toUpperCase(Locale.ROOT);
                return answer.contains("IMAGE") && !answer.contains("TEXT");
            }
        } catch (Exception ignored) {}
        String p = prompt == null ? "" : prompt.toLowerCase(Locale.ROOT);
        String[] fallback = {"draw", "generate image", "create image", "make an image", "paint", "show me a picture", "generate a picture", "create a picture"};
        for (String f : fallback) if (p.contains(f)) return true;
        return false;
    }
}
