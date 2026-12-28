package com.housekeeper.services;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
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
    private final URI endpoint;
    private final String model;
    private final String prompt;
    private final AtomicBoolean working = new AtomicBoolean();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private static final String JOIN = " FROM assistant_facts f JOIN assistant_sessions s ON f.session_id=s.id ";

    public FactService(AssistantService assistant, JdbcTemplate db, TransactionTemplate tx, PgMemoryStore vectors, ObjectMapper json,
            @Value("${HK_FACT_URL:http://127.0.0.1:11434/api/chat}") URI endpoint,
            @Value("${HK_FACT_MODEL:qwen3:4b}") String model) throws java.io.IOException {
        this.assistant=assistant;
        this.db=db;
        this.tx=tx;
        this.vectors=vectors;
        this.json=json;
        this.endpoint=endpoint;
        this.model=model;
        prompt=new ClassPathResource("memory-prompt.txt").getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    public record Fact(long id,String sessionId,int turnNo,String state,String category,String subject,
                       String text,boolean inventory,long timestamp,int version) {}
    public List<Fact> list(long owner,String provider) {
        return db.query("SELECT f.*"+JOIN+"""
                WHERE s.owner_id=? AND s.provider=? AND f.state IN ('active','paused','pending','failed','replaced')
                ORDER BY f.source_time DESC,f.id DESC
                """, (r,n)->new Fact(r.getLong("id"),r.getString("session_id"),r.getInt("turn_no"),
                r.getString("state"),r.getString("category"),r.getString("subject"),r.getString("fact"),
                r.getBoolean("inventory"),r.getTimestamp("source_time").getTime(),r.getInt("version")),owner,provider);
    }

    // Only append new turns. Re-saving an answer or confirming an inventory change is not a new memory.
    public void sync(String session, JsonNode before, JsonNode after, boolean enabled) {
        int first=0;
        while(first<before.size() && first<after.size()
                && before.get(first).path("question").equals(after.get(first).path("question"))
                && before.get(first).path("inventory").equals(after.get(first).path("inventory"))) first++;
        if(first<before.size()) db.update("DELETE FROM assistant_facts WHERE session_id=? AND turn_no>=?",session,first);
        for(int i=first;i<after.size();i++)
            enqueue(session,i,after.get(i),enabled,false);
    }
    private void enqueue(String session,int i,JsonNode turn,boolean enabled,boolean legacyImport) {
        db.update("""
                INSERT INTO assistant_facts(session_id,turn_no,inventory,state,source_time)
                SELECT id,?,?,?,updated_at FROM assistant_sessions WHERE id=?
                """,i,turn.path("inventory").asBoolean(true),enabled?"pending":"skip",session);
        // Pin explicit opt-in at enqueue time. Existing local jobs never become remote.
        if(enabled && !legacyImport) db.update("""
                INSERT INTO assistant_fact_routes(fact_id,model)
                SELECT f.id,t.fact_model FROM assistant_facts f JOIN assistant_sessions s ON s.id=f.session_id
                JOIN assistant_task_models t ON t.user_id=s.owner_id AND t.provider=s.provider
                WHERE f.session_id=? AND f.turn_no=? AND t.fact_model<>''
                """,session,i);
    }

    public int importHistory(long owner,String provider) {
        return tx.execute(status->{
            int count=0;
            var sessions=db.queryForList("""
                    SELECT id FROM assistant_sessions WHERE owner_id=? AND provider=? AND turns <> '[]'
                    ORDER BY updated_at DESC LIMIT 60 FOR UPDATE
                    """,String.class,owner,provider);
            for(String id:sessions) {
                var existing=new HashSet<>(db.queryForList("SELECT turn_no FROM assistant_facts WHERE session_id=?",Integer.class,id));
                var turns=json.readTree(db.queryForObject("SELECT turns FROM assistant_sessions WHERE id=?",String.class,id));
                for(int i=turns.size()-1;i>=0;i--) if(!existing.contains(i)){
                    enqueue(id,i,turns.get(i),true,true);
                    if(++count==100) return count;
                }
            }
            return count;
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

    private JsonNode localFact(String raw) throws Exception {
        var body=Map.of("model",model,"think",false,"stream",false,"format","json",
                "options",Map.of("temperature",0,"num_predict",220),
                "messages",List.of(Map.of("role","system","content",prompt),Map.of("role","user","content",raw)));
        var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(60))
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofByteArray());
        if(response.statusCode()!=200) throw new java.io.IOException();
        return json.readTree(json.readTree(response.body()).at("/message/content").asString());
    }

    boolean processNext() {
        var jobs=db.query("SELECT f.id,s.owner_id,s.provider,s.id,f.turn_no,s.turns"+JOIN+
                " WHERE f.state='pending' ORDER BY f.id LIMIT 1",(r,n)->new Job(
                r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),r.getInt(5),
                json.readTree(r.getString(6)).path(r.getInt(5)).path("question").asString("").strip()));
        if(jobs.isEmpty()) return false;
        Job job=jobs.getFirst();
        try {
            String raw=job.question();
            if(raw.length()<3 || raw.length()>1500 || raw.matches("(?is).*(密码|验证码|密钥|password|api[_ -]?key|[0-9]{10,}|[?？]$).*")) {
                skip(job.id());
                return true;
            }
            var route=db.queryForList("""
                    SELECT r.model FROM assistant_fact_routes r JOIN assistant_task_models t
                    ON t.user_id=? AND t.provider=? AND t.fact_model=r.model WHERE r.fact_id=?
                    """,String.class,job.owner(),job.provider(),job.id());
            JsonNode result=route.isEmpty() ? localFact(raw)
                    : assistant.extractFact(job.owner(),job.provider(),route.getFirst(),prompt,raw);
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
        var ids=db.queryForList("SELECT f.id"+JOIN+"""
                WHERE s.owner_id=? AND s.provider=? AND f.category=? AND f.subject=?
                AND f.state IN ('active','paused','forgotten','replaced')
                ORDER BY f.source_time DESC, f.turn_no DESC, f.id DESC FOR UPDATE
                """,Long.class,job.owner(),job.provider(),category,subject);
        for(long id:ids.stream().skip(1).toList())
            db.update("UPDATE assistant_facts SET state='replaced',version=version+1 WHERE id=? AND state IN ('active','paused')",id);
    }

    public void change(long owner,String provider,long id,int version,String action,String content) {
        var fact=list(owner,provider).stream().filter(f->f.id()==id).findFirst().orElseThrow(ResourceNotFoundException::new);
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
        if(db.update("UPDATE assistant_facts SET state=?,fact=?,version=version+1 WHERE id=? AND version=? AND state=?",
                state,text,id,version,fact.state())==0)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
        vectors.evict(owner,fact.sessionId(),fact.turnNo());
    }
}
