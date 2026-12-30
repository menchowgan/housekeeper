package com.housekeeper.controller;

import com.housekeeper.services.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Component
public class SessionGuard implements WebMvcConfigurer, HandlerInterceptor {
    private final UserService users;
    private final CurrentAccount account;

    public SessionGuard(UserService users, CurrentAccount account) {
        this.users = users;
        this.account = account;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/recover", "/api/auth/register", "/api/auth/logout",
                         "/api/users", "/api/users/**", "/api/health", "/api/health/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("Cache-Control", "no-store");
        var session = request.getSession(false);
        Long id = session == null ? null : (Long) session.getAttribute("userId");
        var user = id == null ? null : users.active(id);
        String expected = request.getHeader("X-Account-Id");
        if (user == null || !Long.valueOf(user.passwordVersion()).equals(session.getAttribute("passwordVersion"))
                || (expected != null && !expected.equals(id.toString()))) {
            response.setStatus(401);
            return false;
        }
        response.setHeader("X-Account-Role",user.role());
        if (!Access.Policy.permits(handler,user.role())) {
            response.setHeader("X-Access-Denied","role");
            response.setStatus(403);
            return false;
        }
        account.bind(user);
        return true;
    }
}
