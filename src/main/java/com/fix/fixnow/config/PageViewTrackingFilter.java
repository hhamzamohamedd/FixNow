package com.fix.fixnow.config;

import com.fix.fixnow.model.PageView;
import com.fix.fixnow.repository.PageViewRepo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class PageViewTrackingFilter extends OncePerRequestFilter {
    private static final String COOKIE = "fixnow_visitor";
    private final PageViewRepo pageViewRepo;

    public PageViewTrackingFilter(PageViewRepo pageViewRepo) { this.pageViewRepo = pageViewRepo; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        chain.doFilter(request, response);
        if (!"GET".equalsIgnoreCase(request.getMethod()) || !acceptsHtml(request)
                || shouldIgnore(request.getRequestURI())) return;

        String visitorId = findVisitor(request);
        if (visitorId == null) {
            visitorId = UUID.randomUUID().toString();
            Cookie cookie = new Cookie(COOKIE, visitorId);
            cookie.setPath("/");
            cookie.setMaxAge(60 * 60 * 24 * 365);
            cookie.setHttpOnly(true);
            response.addCookie(cookie);
        }
        pageViewRepo.save(new PageView(normalizePath(request), visitorId));
    }

    private boolean acceptsHtml(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/html");
    }

    private boolean shouldIgnore(String path) {
        return path.startsWith("/css/") || path.startsWith("/js/") || path.startsWith("/images/")
                || path.startsWith("/api/") || path.startsWith("/admin/") || path.startsWith("/h2-console")
                || path.equals("/error") || path.equals("/favicon.ico");
    }

    private String findVisitor(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) {
            if (COOKIE.equals(cookie.getName()) && cookie.getValue().matches("[a-f0-9-]{36}")) return cookie.getValue();
        }
        return null;
    }

    private String normalizePath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && path.startsWith(context)) path = path.substring(context.length());
        return path.isBlank() ? "/" : path;
    }
}
