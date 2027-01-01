package com.albertai.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class Conversation implements Serializable {
    private String id;
    private String title = "New chat";
    private long updatedAt = System.currentTimeMillis();
    private List<ChatMessage> messages = new ArrayList<>();
    private UploadInfo activeUpload;

    public Conversation() {}

    public Conversation(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public List<ChatMessage> getMessages() { return messages; }
    public void setMessages(List<ChatMessage> messages) { this.messages = messages; }

    public UploadInfo getActiveUpload() { return activeUpload; }
    public void setActiveUpload(UploadInfo activeUpload) { this.activeUpload = activeUpload; }
}
