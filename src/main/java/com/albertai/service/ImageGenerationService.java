package com.albertai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Service
public class ImageGenerationService {
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private final GroqService groqService;

    @Value("${app.hf.token:}")
    private String hfToken;

    public ImageGenerationService(GroqService groqService) {
        this.groqService = groqService;
    }

    public static class ImageResult {
        public final byte[] bytes;
        public final String caption;
        public final String text;
        public ImageResult(byte[] bytes, String caption, String text) {
            this.bytes = bytes; this.caption = caption; this.text = text;
        }
    }

    public String enhancePrompt(String prompt) {
        try {
            // Use Groq to enhance prompt (simple non-stream)
            String body = "{" +
                    "\"model\":\"" + GroqService.TEXT_MODEL + "\"," +
                    "\"temperature\":0.6," +
                    "\"max_completion_tokens\":120," +
                    "\"messages\":[{\"role\":\"user\",\"content\":" + mapper.writeValueAsString(
                    "Rewrite this as a short vivid image-generation prompt (max 40 words). Return only the prompt.\n\nRequest: " + prompt
            ) + "}]}";
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + groqService.getApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                JsonNode root = mapper.readTree(resp.body());
                String out = root.path("choices").get(0).path("message").path("content").asText("").trim();
                if (!out.isBlank()) return out;
            }
        } catch (Exception ignored) {}
        return prompt;
    }

    public ImageResult generate(String prompt) {
        String enhanced = enhancePrompt(prompt);
        // 1) Hugging Face (optional)
        String token = hfToken != null && !hfToken.isBlank() ? hfToken.trim() : System.getenv().getOrDefault("HF_TOKEN", "");
        if (!token.isBlank()) {
            try {
                byte[] img = hfGenerate(enhanced, token);
                if (img != null && img.length > 0) return new ImageResult(img, enhanced, "Generated image.");
            } catch (Exception ignored) {}
        }
        // 2) Stable Horde
        try {
            byte[] img = stableHorde(enhanced);
            if (img != null && img.length > 0) return new ImageResult(img, enhanced, "Generated image (Stable Horde).");
        } catch (Exception ignored) {}
        // 3) Pollinations
        try {
            byte[] img = pollinations(enhanced);
            if (img != null && img.length > 0) return new ImageResult(img, enhanced, "Generated image (Pollinations).");
        } catch (Exception ignored) {}

        throw new RuntimeException("Image generation is unavailable right now. Try again later or add HF_TOKEN for better reliability.");
    }

    private byte[] hfGenerate(String prompt, String token) throws Exception {
        String url = "https://api-inference.huggingface.co/models/stabilityai/stable-diffusion-xl-base-1.0";
        String body = "{\"inputs\":" + mapper.writeValueAsString(prompt) + "}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() >= 200 && resp.statusCode() < 300) return resp.body();
        return null;
    }

    private byte[] stableHorde(String prompt) throws Exception {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("prompt", prompt);
        ObjectNode params = payload.putObject("params");
        params.put("width", 512); params.put("height", 512); params.put("steps", 20);
        HttpRequest submit = HttpRequest.newBuilder(URI.create("https://stablehorde.net/api/v2/generate/async"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("apikey", "0000000000")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
        HttpResponse<String> submitResp = http.send(submit, HttpResponse.BodyHandlers.ofString());
        if (submitResp.statusCode() < 200 || submitResp.statusCode() >= 300) return null;
        String id = mapper.readTree(submitResp.body()).path("id").asText("");
        if (id.isBlank()) return null;
        for (int i = 0; i < 30; i++) {
            Thread.sleep(4000);
            HttpRequest check = HttpRequest.newBuilder(URI.create("https://stablehorde.net/api/v2/generate/check/" + id))
                    .timeout(Duration.ofSeconds(20)).GET().build();
            HttpResponse<String> checkResp = http.send(check, HttpResponse.BodyHandlers.ofString());
            JsonNode status = mapper.readTree(checkResp.body());
            if (status.path("done").asBoolean(false)) {
                HttpRequest resultReq = HttpRequest.newBuilder(URI.create("https://stablehorde.net/api/v2/generate/status/" + id))
                        .timeout(Duration.ofSeconds(30)).GET().build();
                HttpResponse<String> resultResp = http.send(resultReq, HttpResponse.BodyHandlers.ofString());
                JsonNode gens = mapper.readTree(resultResp.body()).path("generations");
                if (gens.isArray() && gens.size() > 0) {
                    String imgUrl = gens.get(0).path("img").asText("");
                    if (!imgUrl.isBlank()) {
                        HttpRequest imgReq = HttpRequest.newBuilder(URI.create(imgUrl)).timeout(Duration.ofSeconds(60)).GET().build();
                        HttpResponse<byte[]> imgResp = http.send(imgReq, HttpResponse.BodyHandlers.ofByteArray());
                        if (imgResp.statusCode() >= 200 && imgResp.statusCode() < 300) return imgResp.body();
                    }
                }
                return null;
            }
        }
        return null;
    }

    private byte[] pollinations(String prompt) throws Exception {
        String url = "https://image.pollinations.ai/prompt/" + URLEncoder.encode(prompt, StandardCharsets.UTF_8) + "?width=1024&height=1024&nologo=true";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(90))
                .header("User-Agent", "Mozilla/5.0").GET().build();
        HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() >= 200 && resp.statusCode() < 300) return resp.body();
        return null;
    }
}
