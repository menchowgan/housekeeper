package com.housekeeper.services;

import com.housekeeper.model.User;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

@Component
@RequestScope
public class CurrentAccount {
    private User user;

    public void bind(User user) { this.user = user; }
    public User user() { return user; }
    public long id() { return user.id(); }
    public boolean memberOrAdmin() { return administrator() || "MEMBER".equals(user.role()); }
    public boolean administrator() { return "ADMIN".equals(user.role()); }
}
