package com.albertai.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api")
public class AuthController {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9]{3,30}$");
    private static final Pattern HAS_LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern HAS_DIGIT = Pattern.compile("\\d");
    private static final Pattern HAS_SPECIAL = Pattern.compile("[^A-Za-z0-9]");

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body, HttpSession session) {
        String username = body.getOrDefault("username", "").trim();
        String password = body.getOrDefault("password", "");

        Map<String, String> errors = validate(username, password);
        if (!errors.isEmpty()) {
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("ok", false);
            resp.put("errors", errors);
            return ResponseEntity.badRequest().body(resp);
        }

        // One-time session login only. Credentials are validated but NOT stored.
        session.setAttribute("loggedIn", true);
        session.setAttribute("username", username);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("username", username);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping("/auth")
    public Map<String, Object> auth(HttpSession session) {
        Object loggedIn = session.getAttribute("loggedIn");
        Object username = session.getAttribute("username");
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("loggedIn", Boolean.TRUE.equals(loggedIn));
        resp.put("username", username == null ? "" : String.valueOf(username));
        return resp;
    }

    private Map<String, String> validate(String username, String password) {
        Map<String, String> errors = new LinkedHashMap<>();

        if (username.isEmpty()) {
            errors.put("username", "Username is required.");
        } else if (!USERNAME_PATTERN.matcher(username).matches()) {
            errors.put("username", "Username must be 3-30 characters and contain only letters and numbers (no special characters).");
        }

        if (password == null || password.isEmpty()) {
            errors.put("password", "Password is required.");
        } else {
            if (password.length() < 8) {
                errors.put("password", "Password must be at least 8 characters long.");
            } else if (!HAS_LETTER.matcher(password).find()) {
                errors.put("password", "Password must include at least one letter.");
            } else if (!HAS_DIGIT.matcher(password).find()) {
                errors.put("password", "Password must include at least one number.");
            } else if (!HAS_SPECIAL.matcher(password).find()) {
                errors.put("password", "Password must include at least one special character.");
            }
        }

        return errors;
    }
}
