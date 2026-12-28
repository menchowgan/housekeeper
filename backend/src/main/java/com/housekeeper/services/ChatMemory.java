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
    public record Hit(String sessionId, String text, double score) {}
    public record Recall(List<Hit> hits, boolean unavailable, boolean indexing) {}
    private record Source(String session, long revision, int ordinal, String text, String digest) {
        String key() { return session+":"+ordinal+":"+digest; }
    }
    private final PgMemoryStore store;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final URI endpoint;
    private final String model;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public ChatMemory(JdbcTemplate db, ObjectMapper json, PgMemoryStore store,
            @Value("${HK_EMBED_URL:http://127.0.0.1:11434/api/embed}") URI endpoint,
            @Value("${HK_EMBED_MODEL:qwen3-embedding:0.6b}") String model) {
        this.store = store;
        this.db = db;
        this.json = json;
        this.endpoint = endpoint;
        this.model = model;
    }

    private static String clip(String text, int length) {
        return text.substring(0, text.offsetByCodePoints(0, Math.min(length, text.codePointCount(0,text.length()))));
    }

    private List<Source> sources(long owner, String provider, ChatInput input) throws NoSuchAlgorithmException {
        var hash = MessageDigest.getInstance("SHA-256");
        var seen = new HashSet<String>();
        input.history().forEach(t -> seen.add(t.question().strip()));
        var result = new ArrayList<Source>();
        db.query("""
                SELECT id,revision,turns FROM assistant_sessions
                WHERE owner_id=? AND provider=? AND turns <> '[]'
                ORDER BY updated_at DESC,id LIMIT 60
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            if (result.size() >= 512) return;
            var turns = json.readTree(rs.getString(3));
            for (int i=turns.size()-1; i>=0 && result.size()<512; i--) {
                var turn = turns.get(i);
                if (!Boolean.TRUE.equals(input.inventory()) && turn.path("inventory").asBoolean(true)) continue;
                String raw = turn.path("question").asString("").strip();
                if (raw.length()<3 || !seen.add(raw)) continue;
                String text = clip(raw, 320);
                String digest = HexFormat.of().formatHex(hash.digest((model+"\n"+text).getBytes(StandardCharsets.UTF_8)));
                result.add(new Source(rs.getString(1), rs.getLong(2), i, text, digest));
            }
        }, owner, provider);
        return result;
    }

    private List<String> embed(List<String> texts) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(12))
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

    public Recall recall(long owner, String provider, ChatInput input) {
        try {
            var sources = sources(owner,provider,input);
            if (sources.isEmpty()) return new Recall(List.of(),false,false);
            var keys = sources.stream().map(Source::key).toList();
            var existing = store.existing(owner,provider,keys);
            var missing = sources.stream().filter(s -> !existing.contains(s.key())).toList();
            var batch = missing.stream().limit(24).toList();
            var texts = new ArrayList<String>();
            texts.add(clip(input.question(),512));
            batch.forEach(s -> texts.add(s.text()));
            var vectors = embed(texts);
            for (int i=0; i<batch.size(); i++) {
                var s = batch.get(i);
                store.put(owner,provider,s.session(),s.ordinal(),s.digest(),vectors.get(i+1));
            }
            var byKey = new HashMap<String,Source>();
            sources.forEach(s -> byKey.put(s.key(),s));
            var valid = new ArrayList<Hit>();
            for (var match : store.nearest(owner,provider,keys,vectors.getFirst())) {
                var s = byKey.get(match.key());
                if (db.queryForObject("SELECT COUNT(*) FROM assistant_sessions WHERE id=? AND owner_id=? AND revision=?",
                        Integer.class,s.session(),owner,s.revision())==1)
                    valid.add(new Hit(s.session(),s.text(),match.score()));
            }
            return new Recall(valid,false,missing.size()>batch.size());
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            org.slf4j.LoggerFactory.getLogger(ChatMemory.class).warn("Memory retrieval unavailable ({})",failure.getClass().getSimpleName());
            return new Recall(List.of(),true,false);
        }
    }
}
