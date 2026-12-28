package com.housekeeper.services;

import com.housekeeper.dto.ChatInput;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.*;

@Service
public class ChatMemory {
    public record Hit(String sessionId, String text, double score, int ordinal) {}
    public record Recall(List<Hit> hits, boolean unavailable, boolean indexing) {}
    private record Source(String session, long factId, int version, int ordinal, String text, String digest) {
        String key() { return session+":"+ordinal+":"+digest; }
    }
    private final PgMemoryStore store;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final URI endpoint;
    private final TaskModels tasks;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public ChatMemory(JdbcTemplate db, ObjectMapper json, PgMemoryStore store,
            @Value("${HK_EMBED_URL:http://127.0.0.1:11434/api/embed}") URI endpoint,
            TaskModels tasks) {
        this.store = store;
        this.db = db;
        this.json = json;
        this.endpoint = endpoint;
        this.tasks = tasks;
    }

    private static String clip(String text, int length) {
        return text.substring(0, text.offsetByCodePoints(0, Math.min(length, text.codePointCount(0,text.length()))));
    }

    private List<Source> sources(long owner, String provider, ChatInput input,String model) throws NoSuchAlgorithmException {
        var hash = MessageDigest.getInstance("SHA-256");
        var seen = new HashSet<String>();
        input.history().forEach(t -> seen.add(t.question().strip()));
        var result = new ArrayList<Source>();
        db.query("""
                SELECT f.session_id,f.id,f.version,f.turn_no,f.fact FROM assistant_facts f
                JOIN assistant_sessions s ON s.id=f.session_id
                WHERE s.owner_id=? AND s.provider=? AND f.state='active' AND (f.inventory=false OR ?=true)
                ORDER BY f.source_time DESC,f.id DESC LIMIT 512
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            String text=rs.getString(5);
            if(!seen.add(text)) return;
            String digest = HexFormat.of().formatHex(hash.digest((model+"\n"+text).getBytes(StandardCharsets.UTF_8)));
            result.add(new Source(rs.getString(1),rs.getLong(2),rs.getInt(3),rs.getInt(4),text,digest));
        }, owner,provider,Boolean.TRUE.equals(input.inventory()));
        return result;
    }

    private List<String> embed(List<String> texts,String model) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(25))
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("model",model,"input",texts)))).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode()!=200) throw new IOException();
        var rows = json.readTree(response.body()).path("embeddings");
        if (!rows.isArray() || rows.size()!=texts.size()) throw new IOException();
        var vectors = new ArrayList<String>();
        for (var row : rows) {
            if (!row.isArray() || row.isEmpty() || row.size()>8192) throw new IOException();
            double norm = 0;
            for (var v : row) norm += v.asDouble()*v.asDouble();
            if (!Double.isFinite(norm) || norm<=0) throw new IOException();
            vectors.add(json.writeValueAsString(row));
        }
        return vectors;
    }

    public Recall recall(long owner, String provider, ChatInput input, ChatAudit audit) {
        long start=System.nanoTime();
        String stage="sources";
        try {
            String model=tasks.embedding(owner,provider);
            var sources = sources(owner,provider,input,model);
            if(audit!=null) {
                audit.put("eligible",sources.size());
                audit.put("embeddingModel",model);
            }
            if (sources.isEmpty()) return new Recall(List.of(),false,false);
            var keys = sources.stream().map(Source::key).toList();
            stage="vector";
            var existing = store.existing(owner,provider,keys);
            var missing = sources.stream().filter(s -> !existing.contains(s.key())).toList();
            var batch = missing.stream().limit(24).toList();
            var texts = new ArrayList<String>();
            texts.add(clip(input.question(),512));
            batch.forEach(s -> texts.add(s.text()));
            if(audit!=null) {
                audit.put("cached",existing.size());
                audit.put("queued",missing.size()-batch.size());
            }
            stage="embedding";
            long embedStart=System.nanoTime();
            var vectors = embed(texts,model);
            if(audit!=null) {
                audit.put("embedMs",ChatAudit.ms(embedStart));
                audit.put("embedded",batch.size());
            }
            stage="vector";
            for (int i=0; i<batch.size(); i++) {
                var s = batch.get(i);
                store.put(owner,provider,s.session(),s.ordinal(),s.digest(),vectors.get(i+1));
            }
            var byKey = new HashMap<String,Source>();
            sources.forEach(s -> byKey.put(s.key(),s));
            var valid = new ArrayList<Hit>();
            long searchStart=System.nanoTime();
            var matches=store.nearest(owner,provider,keys,vectors.getFirst(),audit!=null);
            if(audit!=null) audit.put("searchMs",ChatAudit.ms(searchStart));
            int rank=0;
            for (var match : matches) {
                var s = byKey.get(match.key());
                rank++;
                if(match.score()<0.60 || rank>3) {
                    if(audit!=null) audit.candidate(s.session(),s.ordinal(),match.score(),match.score()<0.60?"threshold":"rank");
                    continue;
                }
                if (db.queryForObject("SELECT COUNT(*) FROM assistant_facts WHERE session_id=? AND id=? AND version=? AND state='active'",
                        Integer.class,s.session(),s.factId(),s.version())==1)
                    valid.add(new Hit(s.session(),s.text(),match.score(),s.ordinal()));
                else if(audit!=null) audit.candidate(s.session(),s.ordinal(),match.score(),"changed");
            }
            return new Recall(valid,false,missing.size()>batch.size());
        } catch (Exception failure) {
            if(audit!=null) audit.put("memoryError",stage);
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            org.slf4j.LoggerFactory.getLogger(ChatMemory.class).warn("Memory retrieval unavailable ({})",failure.getClass().getSimpleName());
            return new Recall(List.of(),true,false);
        } finally {
            if(audit!=null) audit.put("memoryMs",ChatAudit.ms(start));
        }
    }
}
