package com.albertai.service;

import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WebSearchService {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public String getWebContext(String query) {
        if (query == null || query.isBlank()) return "";
        try {
            String url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) return "";
            String html = resp.body();
            // Extract result snippets
            Pattern p = Pattern.compile("class=\"result__snippet\"[^>]*>(.*?)</a>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(html);
            List<String> snippets = new ArrayList<>();
            while (m.find() && snippets.size() < 2) {
                String s = clean(m.group(1));
                if (!s.isBlank()) snippets.add(s);
            }
            // fallback pattern
            if (snippets.isEmpty()) {
                Pattern p2 = Pattern.compile("result__snippet[^>]*>(.*?)<", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
                Matcher m2 = p2.matcher(html);
                while (m2.find() && snippets.size() < 2) {
                    String s = clean(m2.group(1));
                    if (!s.isBlank()) snippets.add(s);
                }
            }
            return String.join("\n", snippets);
        } catch (Exception e) {
            return "";
        }
    }

    private String clean(String s) {
        return s.replaceAll("<[^>]+>", " ")
                .replaceAll("&amp;", "&")
                .replaceAll("&quot;", "\"")
                .replaceAll("&#39;", "'")
                .replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">")
                .replaceAll("&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
