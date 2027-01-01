package com.albertai.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.servlet.HandlerInterceptor;

public class AuthInterceptor implements HandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String path = request.getRequestURI();
        HttpSession session = request.getSession(false);
        boolean loggedIn = session != null && Boolean.TRUE.equals(session.getAttribute("loggedIn"));

        if (loggedIn) return true;

        // Allow login page and static assets needed by it, plus auth endpoints.
        if (isPublic(path)) return true;

        if (path.startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Please log in to continue.\",\"auth\":false}");
            return false;
        }

        response.sendRedirect("/login.html");
        return false;
    }

    private boolean isPublic(String path) {
        return path.equals("/login.html")
                || path.equals("/api/login")
                || path.equals("/api/auth")
                || path.equals("/api/logout")
                || path.equals("/styles.css")
                || path.equals("/app.js")
                || path.equals("/login.js")
                || path.equals("/manifest.json")
                || path.equals("/sw.js")
                || path.equals("/icon-192.png")
                || path.equals("/icon-512.png")
                || path.equals("/favicon.ico")
                || path.startsWith("/error");
    }
}
