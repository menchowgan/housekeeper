package com.housekeeper.services;

import com.housekeeper.model.User;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

@Component
@RequestScope
public class CurrentAccount {
    private User user;
    private FamilyService.Scope home;
    private boolean lockOnWrite;
    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final MembershipLock membershipLock;
    public CurrentAccount(org.springframework.jdbc.core.JdbcTemplate db, MembershipLock membershipLock) {
        this.db=db;
        this.membershipLock=membershipLock;
    }
    public void bindHome(FamilyService.Scope scope,boolean write) {
        home=scope;
        lockOnWrite=write;
    }
    public FamilyService.Scope home() { return home; }

    // Never replace the actor identity for personal settings, chat, memory or plugin events.
    public long familyId() {
        if(lockOnWrite && org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            boolean valid=db.query("SELECT family_id,permission FROM family_members WHERE user_id=?"+membershipLock.clause(),
                (r,n)->r.getLong(1)==home.id() && r.getString(2).equals(home.role().name()),id())
                .stream().findFirst().orElse(false);
            if(!valid) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
            lockOnWrite=false;
        }
        return home.id();
    }

    public void bind(User user) { this.user = user; }
    public User user() { return user; }
    public long id() { return user.id(); }
    public boolean memberOrAdmin() { return administrator() || "MEMBER".equals(user.role()); }
    public boolean administrator() { return "ADMIN".equals(user.role()); }
}
