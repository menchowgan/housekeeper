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

    private final FamilyService families;
    public SessionGuard(UserService users, CurrentAccount account, FamilyService families) {
        this.families=families;
        this.users = users;
        this.account = account;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/recover", "/api/auth/register", "/api/auth/username", "/api/auth/logout",
                         "/api/users", "/api/users/**", "/api/health", "/api/health/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("Cache-Control", "no-store");
        var session = request.getSession(false);
        Long id = session == null ? null : (Long) session.getAttribute("userId");
        var identity = id == null ? null : users.session(id);
        var user = identity == null ? null : identity.user();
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
        if (handler instanceof org.springframework.web.method.HandlerMethod method) {
            Class<?> type=method.getBeanType();
            boolean items=ItemController.class.isAssignableFrom(type);
            boolean plans=FloorPlanController.class.isAssignableFrom(type);
            boolean transfer=InventoryTransferController.class.isAssignableFrom(type);
            boolean shared=items || plans || transfer || RoomController.class.isAssignableFrom(type);
            boolean family=FamilyController.class.isAssignableFrom(type);
            if (shared || family || AssistantController.class.isAssignableFrom(type)
                    || AuthController.class.isAssignableFrom(type) || PromptController.class.isAssignableFrom(type)) {
                var home=new FamilyService.Scope(identity.familyId(),FamilyService.Role.valueOf(identity.permission()));
                boolean write=!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod());
                account.bindHome(home,shared && write);
                response.setHeader("X-Family-Id",Long.toString(home.id()));
                response.setHeader("X-Family-Role",home.role().name());
                if (AuthController.class.isAssignableFrom(type) && "me".equals(method.getMethod().getName()))
                    response.setHeader("X-Family-Invitations",Integer.toString(families.incoming(id)));
                String previous=request.getHeader("X-Family-Id");
                if (previous!=null && !previous.equals(Long.toString(home.id())) && !AuthController.class.isAssignableFrom(type)) {
                    response.setStatus(409);
                    return false;
                }
                boolean adminOnly=transfer || (plans && method.getMethod().getName().equals("exportPlans"));
                if (shared && (write || adminOnly) && !home.manages()
                        && (!items || home.role()!=FamilyService.Role.MEMBER)) {
                    response.setStatus(403);
                    return false;
                }
            }
        }
        return true;
    }
}
