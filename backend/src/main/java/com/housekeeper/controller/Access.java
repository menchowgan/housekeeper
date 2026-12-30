package com.housekeeper.controller;

import java.lang.annotation.*;
import org.springframework.web.method.HandlerMethod;

/** Authenticated endpoints default to administrators unless explicitly shared. */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE,ElementType.METHOD})
@interface Access {
    enum Level { BASIC, MEMBER, ADMIN }
    Level value();

    final class Policy {
        private Policy() {}

        static boolean permits(Object handler,String role) {
            if ("ADMIN".equals(role)) return true;
            if (!(handler instanceof HandlerMethod method)) return false;
            Access access=method.getMethodAnnotation(Access.class);
            if(access==null) access=method.getBeanType().getAnnotation(Access.class);
            if(access==null) return false;
            return switch(access.value()) {
                case BASIC -> "USER".equals(role) || "MEMBER".equals(role);
                case MEMBER -> "MEMBER".equals(role);
                case ADMIN -> false;
            };
        }
    }
}
