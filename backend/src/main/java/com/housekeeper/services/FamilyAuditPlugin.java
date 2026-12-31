package com.housekeeper.services;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static com.housekeeper.services.PluginEvent.Kind;
import static com.housekeeper.services.PluginEvent.Topic;

@Component
public class FamilyAuditPlugin implements FamilyPlugin {
    private final CurrentAccount account;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final MembershipLock lock;

    public FamilyAuditPlugin(CurrentAccount account, JdbcTemplate db, ObjectMapper json, MembershipLock lock) {
        this.account=account;
        this.db=db;
        this.json=json;
        this.lock=lock;
    }

    public record State(long id,String name,Integer quantity,String expiry,Long roomId,String room,
                        Long furnitureId,String furniture) {}
    public record Entry(long id,long actorId,String username,long time,Kind kind,State previous,State current) {}
    public record Page(boolean enabled,boolean canConfigure,List<Entry> entries,Long next) {}
    public enum Filter { STOCK, ROOMS }

    private long authorize(boolean ownerOnly) {
        var home=account.home();
        if(!home.manages() || (ownerOnly && home.role()!=FamilyService.Role.OWNER) ||
            db.query("SELECT user_id FROM family_members WHERE user_id=? AND family_id=? AND permission=?"+lock.clause(),
                (r,n)->r.getLong(1),account.id(),home.id(),home.role().name()).isEmpty())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return home.id();
    }

    @Transactional
    public void configure(boolean enabled) {
        long family=authorize(true);
        if(enabled) db.update("""
            INSERT INTO family_audit_enabled(family_id) VALUES(?)
            ON DUPLICATE KEY UPDATE family_id=family_id
            """,family);
        else db.update("DELETE FROM family_audit_enabled WHERE family_id=?",family);
    }

    private boolean enabled(long family) {
        return !db.query("SELECT family_id FROM family_audit_enabled WHERE family_id=?"+lock.clause(),
            (r,n)->r.getLong(1),family).isEmpty();
    }

    private State decode(String value) {
        return value==null ? null : json.readValue(value,State.class);
    }

    @Transactional
    public Page list(Filter topic,String actor,Long before) {
        long family=authorize(false);
        boolean active=enabled(family);
        String sql="SELECT id,actor_id,username,happened_at,kind,old_state,new_state FROM family_audit WHERE family_id=?";
        List<Object> args=new ArrayList<>();
        args.add(family);
        if(topic!=null) { sql+=" AND topic=?"; args.add(topic.name()); }
        if(actor!=null && !actor.isBlank()) { sql+=" AND username=?"; args.add(actor.trim()); }
        if(before!=null) { sql+=" AND id<?"; args.add(before); }
        var rows=db.query(sql+" ORDER BY id DESC LIMIT 21",(r,n)->new Entry(r.getLong(1),r.getLong(2),
            r.getString(3),r.getLong(4),Kind.valueOf(r.getString(5)),decode(r.getString(6)),decode(r.getString(7))),args.toArray());
        Long next=rows.size()>20 ? rows.get(19).id() : null;
        return new Page(active,account.home().role()==FamilyService.Role.OWNER,rows.stream().limit(20).toList(),next);
    }

    private Map<Long,State> snapshot(long family,Kind kind,Collection<Long> ids) {
        return snapshot(family,kind,ids,"i.id");
    }

    private Map<Long,State> snapshot(long family,Kind kind,Collection<Long> ids,String column) {
        boolean stock=kind.topic==Topic.STOCK;
        String sql=stock ? """
            SELECT i.id,i.name,i.quantity,i.expires_on,r.id,r.name,f.furniture_id,e.label
            FROM items i LEFT JOIN room_items a ON a.item_id=i.id
            LEFT JOIN rooms r ON r.id=a.room_id AND r.owner_id=i.owner_id
            LEFT JOIN furniture_items f ON f.item_id=i.id
            LEFT JOIN floor_plan_elements e ON e.id=f.furniture_id
            WHERE i.owner_id=:family AND %s IN (:ids) ORDER BY i.id FOR UPDATE
            """.formatted(column) : "SELECT id,name FROM rooms WHERE owner_id=:family AND id IN (:ids) ORDER BY id FOR UPDATE";
        Map<Long,State> result=new LinkedHashMap<>();
        new NamedParameterJdbcTemplate(db).query(sql,Map.of("family",family,"ids",ids),r->{
            long id=r.getLong(1);
            result.put(id,stock ? new State(id,r.getString(2),r.getInt(3),r.getString(4),
                r.getObject(5,Long.class),r.getString(6),r.getObject(7,Long.class),r.getString(8))
                : new State(id,r.getString(2),null,null,null,null,null,null));
        });
        return result;
    }

    @Override
    public void added(Kind kind,Collection<Long> ids) {
        if(ids.isEmpty()) return;
        long family=account.familyId();
        if(enabled(family)) save(family,kind,Map.of(),snapshot(family,kind,ids));
    }

    @Override
    public Runnable beforeRelocation(Location source,Collection<Long> ids) {
        long family=account.familyId();
        if(ids.isEmpty() || !enabled(family)) return ()->{};
        return relocation(family,source,ids);
    }

    private Runnable relocation(long family,Location source,Collection<Long> ids) {
        String column=switch(source) {
            case PLAN -> "e.floor_plan_id";
            case FURNITURE -> "f.furniture_id";
            case ROOM -> "a.room_id";
        };
        var previous=snapshot(family,Kind.ITEM_MOVED,ids,column);
        if(previous.isEmpty()) return ()->{};
        return ()->{
            var current=snapshot(family,Kind.ITEM_MOVED,previous.keySet());
            previous.entrySet().removeIf(e->e.getValue().equals(current.get(e.getKey())));
            if(!previous.isEmpty()) save(family,Kind.ITEM_MOVED,previous,current);
        };
    }

    @Override
    public Runnable beforeChange(Kind kind,Collection<Long> ids) {
        long family=account.familyId();
        if(ids.isEmpty() || !enabled(family)) return ()->{};
        var previous=snapshot(family,kind,ids);
        boolean removed=kind==Kind.ITEM_REMOVED || kind==Kind.ROOM_REMOVED;
        Runnable moves=kind==Kind.ROOM_REMOVED ? relocation(family,Location.ROOM,ids) : ()->{};
        return ()->{
            moves.run();
            save(family,kind,previous,removed ? Map.of() : snapshot(family,kind,ids));
        };
    }

    private void save(long family,Kind kind,Map<Long,State> previous,Map<Long,State> current) {
        var ids=new ArrayList<>(previous.isEmpty()?current.keySet():previous.keySet());
        long now=System.currentTimeMillis();
        for(int start=0;start<ids.size();start+=200) {
            var batch=ids.subList(start,Math.min(start+200,ids.size()));
            List<Object> values=new ArrayList<>();
            for(long id:batch) {
                Collections.addAll(values,family,account.id(),account.user().username(),now,kind.topic.name(),kind.name(),
                    previous.containsKey(id)?json.writeValueAsString(previous.get(id)):null,
                    current.containsKey(id)?json.writeValueAsString(current.get(id)):null);
            }
            db.update("""
                INSERT INTO family_audit(family_id,actor_id,username,happened_at,topic,kind,old_state,new_state) VALUES
                """+String.join(",",Collections.nCopies(batch.size(),"(?,?,?,?,?,?,?,?)")),values.toArray());
        }
    }
}
