package com.housekeeper.services;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;

@Service
public class FactService {
    private final AssistantService assistant;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final PgMemoryStore vectors;
    private final ObjectMapper json;
    private final MemoryServices services;
    private final PromptSettings prompts;
    private final PromptLibrary library;
    private final PromptEngine engine;
    private final AtomicBoolean working = new AtomicBoolean();
    private static final String JOIN = " FROM assistant_facts f JOIN assistant_sessions s ON f.session_id=s.id ";

    public FactService(AssistantService assistant, JdbcTemplate db, TransactionTemplate tx, PgMemoryStore vectors, ObjectMapper json,
            MemoryServices services, PromptSettings prompts,PromptLibrary library,PromptEngine engine) {
        this.library=library;
        this.engine=engine;
        this.services=services;
        this.assistant=assistant;
        this.db=db;
        this.tx=tx;
        this.vectors=vectors;
        this.json=json;
        this.prompts=prompts;
    }

    public record Fact(long id,String sessionId,boolean manual,int turnNo,String state,String category,String subject,
                       String text,boolean inventory,long timestamp,int version) {}
    public List<Fact> list(long owner,String provider) {
        return db.query("SELECT f.* FROM assistant_facts f "+"""
                WHERE f.owner_id=? AND f.provider=? AND f.state IN ('active','paused','pending','failed','replaced')
                ORDER BY f.source_time DESC,f.id DESC
                """, this::mapFact,owner,provider);
    }

    private Fact mapFact(java.sql.ResultSet r,int n) throws java.sql.SQLException {
        return new Fact(r.getLong("id"),r.getString("session_id"),r.getBoolean("is_manual"),r.getInt("turn_no"),
                r.getString("state"),r.getString("category"),r.getString("subject"),r.getString("fact"),
                r.getBoolean("inventory"),r.getTimestamp("source_time").getTime(),r.getInt("version"));
    }

    // Caller holds the session row lock. Incomplete extraction jobs cannot survive their source.
    public void detach(long owner,String session,int first,boolean forget) {
        if (!forget) db.update("""
                UPDATE assistant_facts SET session_id=NULL
                WHERE session_id=? AND turn_no>=? AND state IN ('active','paused','replaced')
                """,session,first);
        var ids=db.queryForList("SELECT id FROM assistant_facts WHERE session_id=? AND turn_no>=?",Long.class,session,first);
        db.update("DELETE FROM assistant_facts WHERE session_id=? AND turn_no>=?",session,first);
        if (!ids.isEmpty()) vectors.evictFacts(owner,ids);
    }

    @org.springframework.transaction.annotation.Transactional
    public void create(long owner,String provider,String category,String subject,String text,boolean inventory) {
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,owner);
        db.update("""
                INSERT INTO assistant_facts(owner_id,provider,is_manual,turn_no,inventory,state,category,subject,fact,source_time)
                VALUES (?,?,true,0,?,'active',?,?,?,CURRENT_TIMESTAMP(6))
                """,owner,provider,inventory,category,subject.strip().toLowerCase(Locale.ROOT),text.strip());
        replaceOlder(owner,provider,category,subject.strip().toLowerCase(Locale.ROOT));
    }

    // Only append new turns. Re-saving an answer or confirming an inventory change is not a new memory.
    public void sync(long owner,String session, int offset, JsonNode before, JsonNode after, boolean enabled) {
        int first=0;
        while(first<before.size() && first<after.size()
                && before.get(first).path("question").equals(after.get(first).path("question"))
                && before.get(first).path("inventory").equals(after.get(first).path("inventory"))) first++;
        if(first<before.size()) detach(owner,session,offset+first,false);
        if(first==after.size()) return;
        var source=db.queryForObject("SELECT owner_id,provider,id,updated_at FROM assistant_sessions WHERE id=?",
                (r,n)->new Source(r.getLong(1),r.getString(2),r.getString(3),r.getTimestamp(4)),session);
        var rows=new ArrayList<Pending>();
        for(int i=first;i<after.size();i++)
            rows.add(new Pending(source,offset+i,after.get(i).path("inventory").asBoolean(true)));
        enqueue(rows,enabled);
        // Pin the route only for newly appended turns, never historical imports.
        if(enabled) db.update("""
                INSERT INTO assistant_fact_routes(fact_id,model)
                SELECT f.id,COALESCE(m.route_id,t.fact_model) FROM assistant_facts f JOIN assistant_sessions s ON s.id=f.session_id
                LEFT JOIN assistant_task_models t ON t.user_id=s.owner_id AND t.provider=s.provider
                LEFT JOIN assistant_memory_services m ON m.user_id=s.owner_id AND m.provider=s.provider AND m.task_kind='fact'
                WHERE f.session_id=? AND f.turn_no>=? AND (m.route_id IS NOT NULL OR t.fact_model<>'')
                """,session,offset+first);
    }

    private record Source(long owner,String provider,String id,java.sql.Timestamp updated) {}
    private record Pending(Source source,int turn,boolean inventory) {}

    private void enqueue(List<Pending> rows,boolean enabled) {
        for(int start=0;start<rows.size();start+=100) {
            var part=rows.subList(start,Math.min(start+100,rows.size()));
            var args=new ArrayList<Object>();
            for(var row:part) {
                var s=row.source();
                Collections.addAll(args,s.owner(),s.provider(),s.id(),row.turn(),row.inventory(),
                        enabled?"pending":"skip",s.updated());
            }
            db.update("""
                    INSERT INTO assistant_facts(owner_id,provider,session_id,turn_no,inventory,state,source_time) VALUES
                    """+String.join(",",Collections.nCopies(part.size(),"(?,?,?,?,?,?,?)")),args.toArray());
        }
    }

    public int importHistory(long owner,String provider) {
        return tx.execute(status->{
            record History(Source source,String legacy) {}
            var sessions=db.query("""
                    SELECT id,updated_at,turns FROM assistant_sessions WHERE owner_id=? AND provider=?
                    AND (turns <> '[]' OR EXISTS (SELECT 1 FROM assistant_turns t WHERE t.session_id=assistant_sessions.id))
                    ORDER BY updated_at DESC,id LIMIT 60 FOR UPDATE
                    """,(r,n)->new History(new Source(owner,provider,r.getString(1),r.getTimestamp(2)),r.getString(3)),
                    owner,provider);
            if(sessions.isEmpty()) return 0;
            var ids=sessions.stream().map(h->h.source().id()).toList();
            var placeholders=String.join(",",Collections.nCopies(ids.size(),"?"));
            var missing=new HashMap<String,List<Pending>>();
            var sources=new HashMap<String,Source>();
            sessions.forEach(h->sources.put(h.source().id(),h.source()));
            db.query("""
                    SELECT t.session_id,t.turn_no,t.body FROM assistant_turns t
                    JOIN assistant_sessions s ON s.id=t.session_id
                    LEFT JOIN assistant_facts f ON f.session_id=t.session_id AND f.turn_no=t.turn_no
                    WHERE f.id IS NULL AND t.session_id IN (
                    """+placeholders+") ORDER BY s.updated_at DESC,s.id,t.turn_no DESC LIMIT 100",
                    (org.springframework.jdbc.core.RowCallbackHandler) r->{
                        String id=r.getString(1);
                        missing.computeIfAbsent(id,k->new ArrayList<>()).add(new Pending(sources.get(id),
                                r.getInt(2),json.readTree(r.getString(3)).path("inventory").asBoolean(true)));
                    },ids.toArray());
            var legacy=sessions.stream().filter(h->!"[]".equals(h.legacy())).map(h->h.source().id()).toList();
            var known=new HashMap<String,Set<Integer>>();
            if(!legacy.isEmpty()) db.query("SELECT session_id,turn_no FROM assistant_facts WHERE session_id IN ("+
                    String.join(",",Collections.nCopies(legacy.size(),"?"))+")",
                    (org.springframework.jdbc.core.RowCallbackHandler) r->{
                        known.computeIfAbsent(r.getString(1),k->new HashSet<>()).add(r.getInt(2));
                    },legacy.toArray());
            var rows=new ArrayList<Pending>();
            for(var h:sessions) {
                String id=h.source().id();
                for(var row:missing.getOrDefault(id,List.of())) if(rows.size()<100) rows.add(row);
                if(rows.size()==100) break;
                var turns=json.readTree(h.legacy());
                var existing=known.getOrDefault(id,Set.of());
                for(int i=turns.size()-1;i>=0 && rows.size()<100;i--) if(!existing.contains(i))
                    rows.add(new Pending(h.source(),i,turns.get(i).path("inventory").asBoolean(true)));
            }
            enqueue(rows,true);
            return rows.size();
        });
    }

    private record Job(long id,long owner,String provider,String session,int turn,String question) {}

    @Scheduled(fixedDelay=1500)
    public void startExtraction() {
        if(!working.compareAndSet(false,true)) return;
        Thread.startVirtualThread(()->{
            try {
                for(int i=0;i<8 && processNext();i++) { /* bounded batch */ }
            } finally { working.set(false); }
        });
    }

    boolean processNext() {
        var jobs=db.query("SELECT f.id,s.owner_id,s.provider,s.id,f.turn_no,s.turns,t.body"+JOIN+
                " LEFT JOIN assistant_turns t ON t.session_id=s.id AND t.turn_no=f.turn_no"+
                " JOIN users u ON u.id=s.owner_id AND u.status='ACTIVE' AND u.role IN ('MEMBER','ADMIN')"+
                " WHERE f.state='pending' ORDER BY f.id LIMIT 1",(r,n)->new Job(
                r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),r.getInt(5),
                (r.getString(7)==null?json.readTree(r.getString(6)).path(r.getInt(5)):json.readTree(r.getString(7))).path("question").asString("").strip()));
        if(jobs.isEmpty()) return false;
        Job job=jobs.getFirst();
        try {
            String raw=job.question();
            if(raw.length()<3 || raw.length()>1500 || raw.matches("(?is).*(密码|验证码|密钥|password|api[_ -]?key|[0-9]{10,}|[?？]$).*")) {
                skip(job.id());
                return true;
            }
            var route=db.queryForList("SELECT model FROM assistant_fact_routes WHERE fact_id=?",String.class,job.id());
            var preset=library.resolve(job.owner(),job.provider(),job.session());
            var target=route.isEmpty()?services.fallback(job.owner(),job.provider(),"fact"):services.target(job.owner(),job.provider(),"fact");
            String model=route.isEmpty() || route.getFirst().equals(target.version())?target.model():route.getFirst();
            var input=new PromptEngine.Input(job.owner(),job.provider(),job.session(),model,raw,false,true,false);
            String prompt=prompts.extraction(engine.render(preset,input,"fact",null).text());
            JsonNode result;
            if(route.isEmpty()) {
                result=services.fact(job.owner(),job.provider(),target,prompt,raw);
            } else {
                String pinned=route.getFirst();
                if(pinned.equals(target.version())) result=services.fact(job.owner(),job.provider(),target,prompt,raw);
                else if(target.type().equals("default") && db.queryForObject("""
                        SELECT COUNT(*) FROM assistant_task_models WHERE user_id=? AND provider=? AND fact_model=?
                        """,Integer.class,job.owner(),job.provider(),pinned)==1)
                    result=assistant.extractFact(job.owner(),job.provider(),pinned,prompt,raw);
                else { skip(job.id()); return true; }
            }
            String category=result.path("category").asString("");
            String subject=result.path("subject").asString("").strip().toLowerCase(Locale.ROOT);
            String text=result.path("quote").asString("").strip();
            if(category.equals("skip")) skip(job.id());
            else {
                if(!Set.of("preference","storage","rule","size","brand").contains(category)
                        || subject.isBlank() || subject.length()>80 || text.length()<3 || text.length()>320 || !raw.contains(text))
                    throw new IllegalArgumentException();
                tx.executeWithoutResult(status->apply(job,category,subject,text));
            }
        } catch(Exception e) {
            if(e instanceof InterruptedException) Thread.currentThread().interrupt();
            db.update("UPDATE assistant_facts SET state='failed' WHERE id=? AND state='pending'",job.id());
            return false;
        }
        return true;
    }
    private void skip(long id) {
        db.update("UPDATE assistant_facts SET state='skip' WHERE id=? AND state='pending'",id);
    }
    private void apply(Job job,String category,String subject,String text) {
        // Serialize updates per account; a slow extraction cannot override a later statement.
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,job.owner());
        if(db.update("UPDATE assistant_facts SET category=?,subject=?,fact=?,state='active' WHERE id=? AND state='pending'",
                category,subject,text,job.id())!=1) return;
        replaceOlder(job.owner(),job.provider(),category,subject);
    }

    private void replaceOlder(long owner,String provider,String category,String subject) {
        var ids=db.queryForList("SELECT f.id FROM assistant_facts f "+"""
                WHERE f.owner_id=? AND f.provider=? AND f.category=? AND f.subject=?
                AND f.state IN ('active','paused','forgotten','replaced')
                ORDER BY f.source_time DESC, f.turn_no DESC, f.id DESC LIMIT 1 FOR UPDATE
                """,Long.class,owner,provider,category,subject);
        if(!ids.isEmpty()) db.update("""
                UPDATE assistant_facts SET state='replaced',version=version+1
                WHERE owner_id=? AND provider=? AND category=? AND subject=? AND id<>? AND state IN ('active','paused')
                """,owner,provider,category,subject,ids.getFirst());
    }

    public void change(long owner,String provider,long id,int version,String action,String content) {
        var fact=db.query("""
                SELECT * FROM assistant_facts WHERE owner_id=? AND provider=? AND id=?
                AND state IN ('active','paused','pending','failed','replaced')
                """,this::mapFact,owner,provider,id).stream().findFirst().orElseThrow(ResourceNotFoundException::new);
        String state=switch(action){
            case "pause" -> fact.state().equals("active")?"paused":null;
            case "resume" -> fact.state().equals("paused")?"active":null;
            case "retry" -> fact.state().equals("failed")?"pending":null;
            case "edit" -> Set.of("active","paused").contains(fact.state()) && content!=null && !content.isBlank()?fact.state():null;
            case "forget" -> "forgotten";
            default -> null;
        };
        if(state==null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        String text=action.equals("forget")?"":action.equals("edit")?content.strip():fact.text();
        if(db.update("UPDATE assistant_facts SET state=?,fact=?,subject=CASE WHEN ? THEN '' ELSE subject END,version=version+1 WHERE id=? AND version=? AND state=?",
                state,text,action.equals("forget"),id,version,fact.state())==0)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
        vectors.evictFacts(owner,List.of(id));
        if (fact.sessionId()!=null) vectors.evict(owner,fact.sessionId(),fact.turnNo());
    }
}
