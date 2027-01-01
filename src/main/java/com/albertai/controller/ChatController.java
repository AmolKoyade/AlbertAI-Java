package com.albertai.controller;

import com.albertai.model.ChatMessage;
import com.albertai.model.UploadInfo;
import com.albertai.service.DocumentService;
import com.albertai.service.GroqService;
import com.albertai.service.ImageGenerationService;
import com.albertai.service.WebSearchService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api")
public class ChatController {
    private static final String SESSION_MESSAGES = "messages";
    private static final String SESSION_UPLOAD = "activeUpload";
    private static final String SUMMARY_PROMPT = "Summarize the attached document. Give the key points, main findings, and any important numbers or dates in clear bullet points.";
    private static final String IMAGE_PROMPT = "What's in this image? Describe it in detail.";

    private final GroqService groqService;
    private final DocumentService documentService;
    private final WebSearchService webSearchService;
    private final ImageGenerationService imageGenerationService;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public ChatController(GroqService groqService, DocumentService documentService, WebSearchService webSearchService, ImageGenerationService imageGenerationService) {
        this.groqService = groqService;
        this.documentService = documentService;
        this.webSearchService = webSearchService;
        this.imageGenerationService = imageGenerationService;
    }

    @GetMapping("/state")
    public Map<String, Object> state(HttpSession session) {
        List<ChatMessage> messages = getMessages(session);
        UploadInfo upload = (UploadInfo) session.getAttribute(SESSION_UPLOAD);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("messages", messages);
        resp.put("hasUpload", upload != null);
        if (upload != null) {
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("name", upload.getName());
            u.put("size", upload.getSize());
            u.put("image", upload.isImage());
            u.put("ext", ext(upload.getName()));
            resp.put("upload", u);
        }
        resp.put("hasApiKey", groqService.hasApiKey());
        Object username = session.getAttribute("username");
        resp.put("username", username == null ? "" : String.valueOf(username));
        return resp;
    }

    @PostMapping("/upload")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file, HttpSession session) {
        try {
            UploadInfo info = documentService.process(file);
            // if upload is image but there is no text, that's fine
            session.setAttribute(SESSION_UPLOAD, info);
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("name", info.getName());
            u.put("size", info.getSize());
            u.put("image", info.isImage());
            u.put("ext", ext(info.getName()));
            return ResponseEntity.ok(u);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Could not read file: " + e.getMessage()));
        }
    }

    @PostMapping("/remove-upload")
    public Map<String, Object> removeUpload(HttpSession session) {
        session.removeAttribute(SESSION_UPLOAD);
        return Map.of("ok", true);
    }

    @PostMapping("/new-chat")
    public Map<String, Object> newChat(HttpSession session) {
        session.setAttribute(SESSION_MESSAGES, new ArrayList<ChatMessage>());
        session.removeAttribute(SESSION_UPLOAD);
        return Map.of("ok", true);
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody Map<String, Object> body, HttpSession session) {
        SseEmitter emitter = new SseEmitter(0L);
        executor.execute(() -> {
            try {
                String prompt = String.valueOf(body.getOrDefault("prompt", "")).trim();
                boolean summarize = Boolean.TRUE.equals(body.get("summarize"));
                boolean hasNewUpload = body.get("uploadName") != null; // frontend indicates attached file sent now

                List<ChatMessage> messages = getMessages(session);
                UploadInfo activeUpload = (UploadInfo) session.getAttribute(SESSION_UPLOAD);

                if (summarize) {
                    if (activeUpload == null || activeUpload.isImage()) {
                        sendEvent(emitter, "error", "Please attach a document to summarize.");
                        emitter.complete();
                        return;
                    }
                    prompt = SUMMARY_PROMPT;
                }

                if (prompt.isBlank()) {
                    // if image attached and no prompt
                    if (activeUpload != null && activeUpload.isImage()) prompt = IMAGE_PROMPT;
                    else if (activeUpload != null) prompt = SUMMARY_PROMPT;
                }

                if (prompt.isBlank()) {
                    sendEvent(emitter, "error", "Please enter a message.");
                    emitter.complete();
                    return;
                }

                // Show user message
                String displayPrompt = prompt;
                if (hasNewUpload && activeUpload != null) {
                    displayPrompt = "📎 " + activeUpload.getName() + "\n\n" + prompt;
                }
                ChatMessage userMsg = new ChatMessage("user", displayPrompt);
                messages.add(userMsg);
                sendEvent(emitter, "user", displayPrompt);

                // image generation path (only when no active upload)
                if (activeUpload == null && groqService.isImageRequest(prompt)) {
                    sendEvent(emitter, "status", "Generating image...");
                    try {
                        ImageGenerationService.ImageResult result = imageGenerationService.generate(prompt);
                        String b64 = Base64.getEncoder().encodeToString(result.bytes);
                        ChatMessage asst = ChatMessage.image("assistant", result.text, b64, result.caption);
                        messages.add(asst);
                        Map<String, Object> payload = new LinkedHashMap<>();
                        payload.put("content", result.text);
                        payload.put("imageBase64", b64);
                        payload.put("caption", result.caption);
                        sendEvent(emitter, "image", toJson(payload));
                        session.setAttribute(SESSION_MESSAGES, messages);
                        emitter.complete();
                        return;
                    } catch (Exception e) {
                        ChatMessage asst = new ChatMessage("assistant", "Image generation failed: " + e.getMessage());
                        messages.add(asst);
                        sendEvent(emitter, "error", "Image generation failed: " + e.getMessage());
                        session.setAttribute(SESSION_MESSAGES, messages);
                        emitter.complete();
                        return;
                    }
                }

                if (!groqService.hasApiKey()) {
                    String msg = "GROQ_API_KEY not found. Set it in PowerShell ($env:GROQ_API_KEY=\"...\") and restart the app.";
                    messages.add(new ChatMessage("assistant", msg));
                    session.setAttribute(SESSION_MESSAGES, messages);
                    sendEvent(emitter, "error", msg);
                    emitter.complete();
                    return;
                }

                // Text/vision chat
                String answer = handleTextChat(prompt, activeUpload, messages, emitter);

                ChatMessage assistantMsg = new ChatMessage("assistant", answer);
                messages.add(assistantMsg);
                session.setAttribute(SESSION_MESSAGES, messages);

                // Images are one-shot
                if (activeUpload != null && activeUpload.isImage()) {
                    session.removeAttribute(SESSION_UPLOAD);
                    sendEvent(emitter, "upload_cleared", "true");
                }

                sendEvent(emitter, "done", "ok");
                emitter.complete();
            } catch (Exception e) {
                try {
                    sendEvent(emitter, "error", String.valueOf(e.getMessage()));
                    emitter.complete();
                } catch (Exception ignored) {}
            }
        });
        return emitter;
    }

    private String handleTextChat(String prompt, UploadInfo upload, List<ChatMessage> messages, SseEmitter emitter) throws Exception {
        String fileTxt = "";
        boolean isImg = false;
        String b64Img = null;
        if (upload != null) {
            if (upload.isImage()) {
                isImg = true;
                b64Img = upload.getImageBase64();
            } else {
                fileTxt = upload.getExtractedText() == null ? "" : upload.getExtractedText();
            }
        }

        String webInfo = "";
        if (upload == null) {
            sendEvent(emitter, "status", "Researching...");
            webInfo = webSearchService.getWebContext(prompt);
        }

        // Build history excluding the just-added current user message
        List<ChatMessage> prior = messages.size() > 0 ? messages.subList(0, messages.size() - 1) : Collections.emptyList();
        List<Map<String, Object>> history = groqService.buildTextHistory(prior);

        if (isImg && b64Img != null) {
            String textPart = "Question: " + prompt;
            List<Map<String, Object>> visionHistory = new ArrayList<>(history);
            Map<String, Object> user = new LinkedHashMap<>();
            user.put("role", "user");
            List<Object> parts = new ArrayList<>();
            Map<String, Object> text = new LinkedHashMap<>();
            text.put("type", "text");
            text.put("text", textPart);
            parts.add(text);
            Map<String, Object> img = new LinkedHashMap<>();
            img.put("type", "image_url");
            Map<String, Object> imgUrl = new LinkedHashMap<>();
            imgUrl.put("url", "data:image/jpeg;base64," + b64Img);
            img.put("image_url", imgUrl);
            parts.add(img);
            user.put("content", parts);
            visionHistory.add(user);

            Exception last = null;
            for (String model : GroqService.VISION_MODELS) {
                try {
                    final StringBuilder sb = new StringBuilder();
                    sendEvent(emitter, "status", "");
                    groqService.streamCompletion(model, visionHistory, delta -> {
                        sb.append(delta);
                        sendEvent(emitter, "delta", delta);
                    });
                    return sb.toString();
                } catch (Exception e) {
                    last = e;
                    if (!groqService.isModelNotFound(e)) break;
                }
            }
            // fallback to text
            sendEvent(emitter, "status", "Image analysis unavailable; answering without image...");
            List<Map<String, Object>> fallback = new ArrayList<>(history);
            fallback.add(Map.of("role", "user", "content", prompt));
            final StringBuilder sb = new StringBuilder();
            groqService.streamCompletion(GroqService.TEXT_MODEL, fallback, delta -> { sb.append(delta); sendEvent(emitter, "delta", delta); });
            return sb.toString() + (last != null ? "" : "");
        }

        String userMessage = "Question: " + prompt;
        if (!fileTxt.isBlank()) {
            userMessage = "Use the attached document below (and the conversation history when the user asks about earlier messages) to answer. " +
                    "For questions about the document's contents, use ONLY the document and say clearly if the answer is not in it.\n\n" +
                    "Attached document (" + (upload == null ? "file" : upload.getName()) + "):\n" + fileTxt + "\n\n" + userMessage;
        } else if (upload != null && !isImg) {
            userMessage = "The user attached '" + upload.getName() + "' but no text could be extracted from it.\n\n" + userMessage;
        }
        if (webInfo != null && !webInfo.isBlank()) {
            userMessage = "Web context:\n" + webInfo + "\n\n" + userMessage;
        }
        history.add(Map.of("role", "user", "content", userMessage));

        final StringBuilder sb = new StringBuilder();
        sendEvent(emitter, "status", "");
        groqService.streamCompletion(GroqService.TEXT_MODEL, history, delta -> {
            sb.append(delta);
            sendEvent(emitter, "delta", delta);
        });
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private List<ChatMessage> getMessages(HttpSession session) {
        Object o = session.getAttribute(SESSION_MESSAGES);
        if (o instanceof List) return (List<ChatMessage>) o;
        List<ChatMessage> list = new ArrayList<>();
        session.setAttribute(SESSION_MESSAGES, list);
        return list;
    }

    private void sendEvent(SseEmitter emitter, String name, String data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data == null ? "" : data));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private String toJson(Object o) {
        try { return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(o); }
        catch (Exception e) { return "{}"; }
    }

    private String ext(String name) {
        if (name == null || !name.contains(".")) return "FILE";
        return name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
    }
}
