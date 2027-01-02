package com.housekeeper.services;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FamilyService {
    private final JdbcTemplate db;
    private final CurrentAccount account;
    private final org.springframework.context.ApplicationEventPublisher events;
    public FamilyService(JdbcTemplate db, CurrentAccount account, org.springframework.context.ApplicationEventPublisher events) {
        this.events=events;
        this.db=db;
        this.account=account;
    }

    public enum Role { OWNER, MANAGER, MEMBER, GUEST }
    public record Scope(long id, Role role) {
        public boolean manages() { return role==Role.OWNER || role==Role.MANAGER; }
        boolean mayAssign(Role target) {
            return target!=Role.OWNER && manages() && (role==Role.OWNER || target!=Role.MANAGER);
        }
    }
    public record Person(long id,String username,String nickname,String avatar,Role role) {}
    public record Invite(String id,String family,String username,Role role,long expiresAt) {}
    public record Home(String name,Role role,List<Person> members,List<Invite> received,List<Invite> sent) {}

    private static void permit(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private static void check(boolean ok) {
        if (!ok) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    public int incoming(long actor) {
        return db.queryForObject("SELECT COUNT(*) FROM family_invitations WHERE invitee_id=? AND expires_at>?",
            Integer.class,actor,System.currentTimeMillis());
    }

    public Scope scope(long actor) {
        return db.query("SELECT family_id,permission FROM family_members WHERE user_id=?",
            (r,n)->new Scope(r.getLong(1),Role.valueOf(r.getString(2))),actor)
            .stream().findFirst().orElseThrow(ResourceNotFoundException::new);
    }

    // Lock the actor, household owner and target in stable order before any membership change.
    private Map<Long,Scope> lock(long family,long target) {
        Map<Long,Scope> rows=new HashMap<>();
        db.query("""
            SELECT user_id,family_id,permission FROM family_members
            WHERE user_id IN (?,?,?) ORDER BY user_id FOR UPDATE
            """,r->{ rows.put(r.getLong(1),new Scope(r.getLong(2),Role.valueOf(r.getString(3)))); },
            account.id(),family,target);
        check(rows.containsKey(target) && rows.containsKey(family) &&
              account.home().equals(rows.get(account.id())) && rows.get(family).role()==Role.OWNER);
        return rows;
    }

    private static final String PEOPLE="""
        SELECT u.id,u.username,p.nickname,p.avatar,m.permission FROM users u
        JOIN family_members m ON m.user_id=u.id LEFT JOIN user_profiles p ON p.user_id=u.id
        """;
    private List<Person> people(String condition, Object key,boolean showRole) {
        return db.query(PEOPLE+condition,(r,n)->new Person(r.getLong(1),r.getString(2),r.getString(3),
            r.getString(4)==null?null:AvatarStorage.PREFIX+r.getString(4),
            showRole?Role.valueOf(r.getString(5)):null),key);
    }

    public Person search(String username) {
        permit(account.home().manages());
        return people(" WHERE LOWER(u.username)=LOWER(?) AND u.status='ACTIVE'",username.strip(),false)
            .stream().findFirst().orElseThrow(ResourceNotFoundException::new);
    }

    private List<Invite> invitations(boolean inbox) {
        String join=inbox?"i.inviter_id":"i.invitee_id";
        String key=inbox?"i.invitee_id":"i.family_id";
        return db.query("""
            SELECT i.id,f.name,u.username,i.permission,i.expires_at FROM family_invitations i
            JOIN families f ON f.id=i.family_id JOIN users u ON u.id=
            """+join+" WHERE "+key+"=? AND i.expires_at>? ORDER BY i.expires_at DESC,i.id",
            (r,n)->new Invite(r.getString(1),r.getString(2),r.getString(3),Role.valueOf(r.getString(4)),r.getLong(5)),
            inbox?account.id():account.home().id(),System.currentTimeMillis());
    }

    @Transactional(readOnly=true)
    public Home get() {
        var home=account.home();
        check(home.equals(scope(account.id())));
        return new Home(db.queryForObject("SELECT name FROM families WHERE id=?",String.class,home.id()),
            home.role(),people(" WHERE m.family_id=? ORDER BY CASE WHEN m.permission='OWNER' THEN 0 ELSE 1 END,u.id",home.id(),true),
            invitations(true),home.manages()?invitations(false):List.of());
    }

    @Transactional
    public void rename(String name) {
        var home=account.home();
        permit(home.role()==Role.OWNER);
        lock(home.id(),account.id());
        db.update("UPDATE families SET name=? WHERE id=?",name.strip(),home.id());
    }

    @Transactional
    public void invite(String username,Role role) {
        var home=account.home();
        permit(home.mayAssign(role));
        long target=search(username).id();
        check(target!=account.id());
        var rows=lock(home.id(),target);
        check(rows.get(target).role()==Role.OWNER && target!=home.id());
        long now=System.currentTimeMillis();
        db.update("DELETE FROM family_invitations WHERE family_id=? AND invitee_id=? AND expires_at<=?",home.id(),target,now);
        String invitation=UUID.randomUUID().toString();
        long expires=now+java.time.Duration.ofDays(7).toMillis();
        db.update("INSERT INTO family_invitations(id,family_id,inviter_id,invitee_id,permission,expires_at) VALUES(?,?,?,?,?,?)",
            invitation,home.id(),account.id(),target,role.name(),expires);
        events.publishEvent(new InvitationExpiry.ScheduledInvite(invitation,expires));
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void respond(String id,String action) {
        long me=account.id();
        var home=account.home();
        if ("reject".equals(action)) {
            check(db.update("DELETE FROM family_invitations WHERE id=? AND invitee_id=?",id,me)==1);
        } else if ("cancel".equals(action)) {
            permit(home.manages());
            lock(home.id(),me);
            check(db.update("DELETE FROM family_invitations WHERE id=? AND family_id=? AND (permission<>'MANAGER' OR inviter_id=?)",
                id,home.id(),me)==1);
        } else {
            permit("accept".equals(action));
            check(home.role()==Role.OWNER);
            var family=db.query("SELECT family_id FROM family_invitations WHERE id=? AND invitee_id=?",
                (r,n)->r.getLong(1),id,me).stream().findFirst().orElseThrow(ResourceNotFoundException::new);
            lock(family,me);
            check(db.queryForObject("SELECT COUNT(*) FROM family_members WHERE family_id=?",Long.class,me)==1);
            String role=db.query("""
                SELECT permission FROM family_invitations WHERE id=? AND family_id=? AND invitee_id=?
                AND expires_at>? FOR UPDATE
                """,(r,n)->r.getString(1),id,family,me,System.currentTimeMillis())
                .stream().findFirst().orElseThrow(ResourceNotFoundException::new);
            db.update("UPDATE family_members SET family_id=?,permission=? WHERE user_id=?",family,role,me);
            db.update("DELETE FROM family_invitations WHERE invitee_id=? OR family_id=?",me,me);
        }
    }

    @Transactional
    public void member(long target,Role next) {
        var home=account.home();
        var other=lock(home.id(),target).get(target);
        check(other.id()==home.id());
        boolean leaving=target==account.id() && next==null && home.role()!=Role.OWNER;
        permit(leaving || (target!=account.id() && home.mayAssign(other.role()) &&
            (next==null || home.mayAssign(next))));
        if (next!=Role.MANAGER)
            db.update("DELETE FROM family_invitations WHERE family_id=? AND inviter_id=?",home.id(),target);
        db.update("UPDATE family_members SET family_id=?,permission=? WHERE user_id=?",
            next==null?target:home.id(),next==null?"OWNER":next.name(),target);
    }
}
