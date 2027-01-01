package com.albertai.model;

import java.io.Serializable;

public class ChatMessage implements Serializable {
    private String role;      // user | assistant
    private String content;
    private String kind;      // text | image
    private String imageBase64;
    private String caption;

    public ChatMessage() {}

    public ChatMessage(String role, String content) {
        this.role = role;
        this.content = content;
        this.kind = "text";
    }

    public static ChatMessage image(String role, String content, String imageBase64, String caption) {
        ChatMessage m = new ChatMessage(role, content);
        m.kind = "image";
        m.imageBase64 = imageBase64;
        m.caption = caption;
        return m;
    }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getImageBase64() { return imageBase64; }
    public void setImageBase64(String imageBase64) { this.imageBase64 = imageBase64; }
    public String getCaption() { return caption; }
    public void setCaption(String caption) { this.caption = caption; }
}
