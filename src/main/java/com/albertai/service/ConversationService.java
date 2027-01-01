package com.albertai.service;

import com.albertai.model.ChatMessage;
import com.albertai.model.Conversation;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class ConversationService {
    private static final String KEY_CONVERSATIONS = "conversations";
    private static final String KEY_CURRENT_ID = "currentConversationId";

    @SuppressWarnings("unchecked")
    private Map<String, Conversation> store(HttpSession session) {
        Object o = session.getAttribute(KEY_CONVERSATIONS);
        if (o instanceof Map) return (Map<String, Conversation>) o;
        Map<String, Conversation> map = new LinkedHashMap<>();
        session.setAttribute(KEY_CONVERSATIONS, map);
        return map;
    }

    public Conversation current(HttpSession session) {
        Map<String, Conversation> map = store(session);
        String id = String.valueOf(session.getAttribute(KEY_CURRENT_ID));
        Conversation conv = map.get(id);
        if (conv == null) {
            conv = create(session);
        }
        return conv;
    }

    public String currentId(HttpSession session) {
        return current(session).getId();
    }

    public Conversation create(HttpSession session) {
        Map<String, Conversation> map = store(session);
        Conversation conv = new Conversation(UUID.randomUUID().toString());
        map.put(conv.getId(), conv);
        session.setAttribute(KEY_CURRENT_ID, conv.getId());
        return conv;
    }

    public Conversation open(HttpSession session, String id) {
        Map<String, Conversation> map = store(session);
        Conversation conv = map.get(id);
        if (conv != null) {
            session.setAttribute(KEY_CURRENT_ID, conv.getId());
        }
        return conv;
    }

    public boolean delete(HttpSession session, String id) {
        Map<String, Conversation> map = store(session);
        Conversation removed = map.remove(id);
        if (removed == null) return false;
        if (id.equals(session.getAttribute(KEY_CURRENT_ID))) {
            Conversation newest = newest(map);
            if (newest == null) newest = create(session);
            else session.setAttribute(KEY_CURRENT_ID, newest.getId());
        }
        return true;
    }

    public void clear(HttpSession session) {
        store(session).clear();
        create(session);
    }

    public List<Map<String, Object>> list(HttpSession session) {
        Map<String, Conversation> map = store(session);
        List<Conversation> all = new ArrayList<>(map.values());
        all.sort(Comparator.comparingLong(Conversation::getUpdatedAt).reversed());
        String currentId = String.valueOf(session.getAttribute(KEY_CURRENT_ID));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Conversation c : all) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", c.getId());
            item.put("title", c.getTitle() == null ? "New chat" : c.getTitle());
            item.put("updatedAt", c.getUpdatedAt());
            item.put("current", c.getId().equals(currentId));
            item.put("preview", preview(c));
            out.add(item);
        }
        return out;
    }

    public void touch(Conversation conv) {
        conv.setUpdatedAt(System.currentTimeMillis());
        if ("New chat".equals(conv.getTitle())) {
            String title = titleFrom(conv.getMessages());
            if (title != null) conv.setTitle(title);
        }
    }

    private Conversation newest(Map<String, Conversation> map) {
        return map.values().stream().max(Comparator.comparingLong(Conversation::getUpdatedAt)).orElse(null);
    }

    private String preview(Conversation conv) {
        for (ChatMessage m : conv.getMessages()) {
            if ("user".equals(m.getRole()) && m.getContent() != null && !m.getContent().isBlank()) {
                return clean(m.getContent(), 110);
            }
        }
        return "";
    }

    private String titleFrom(List<ChatMessage> messages) {
        for (ChatMessage m : messages) {
            if ("user".equals(m.getRole()) && m.getContent() != null && !m.getContent().isBlank()) {
                return clean(m.getContent(), 42);
            }
        }
        return null;
    }

    private String clean(String text, int max) {
        String s = text.replaceFirst("^📎[^\\n]*\\n+", "");
        s = s.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > max) s = s.substring(0, max).trim() + "…";
        return s;
    }
}
