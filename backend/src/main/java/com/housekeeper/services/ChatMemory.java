package com.housekeeper.services;

import com.housekeeper.dto.ChatInput;
import com.housekeeper.dto.ContextPolicy;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ChatMemory {
    public record Hit(String sessionId, String text, double score, int ordinal) {}
    public record Recall(List<Hit> hits, boolean unavailable, boolean indexing) {}
    private record Source(String session, long factId, int version, int ordinal, String text, String digest) {
        String key() { return PgMemoryStore.factKey(factId)+":"+version+":"+digest; }
    }
    private final PgMemoryStore store;
    private final JdbcTemplate db;
    private final MemoryServices services;

    public ChatMemory(JdbcTemplate db, PgMemoryStore store, MemoryServices services) {
        this.services=services;
        this.store = store;
        this.db = db;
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
                WHERE f.owner_id=? AND f.provider=? AND f.state='active' AND (f.inventory=false OR ?=true)
                ORDER BY f.source_time DESC,f.id DESC LIMIT 512
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            String text=rs.getString(5);
            if(!seen.add(text)) return;
            String digest = HexFormat.of().formatHex(hash.digest((model+"\n"+text).getBytes(StandardCharsets.UTF_8)));
            result.add(new Source(rs.getString(1)==null?PgMemoryStore.factKey(rs.getLong(2)):rs.getString(1),rs.getLong(2),rs.getInt(3),rs.getInt(4),text,digest));
        }, owner,provider,Boolean.TRUE.equals(input.inventory()));
        return result;
    }

    public Recall recall(long owner, String provider, ChatInput input, ChatAudit audit, ContextPolicy policy) {
        long start=System.nanoTime();
        String stage="sources";
        try {
            var target=services.target(owner,provider,"embed");
            var sources = sources(owner,provider,input,target.identity());
            if(audit!=null) {
                audit.put("eligible",sources.size());
                audit.put("embeddingModel",target.model());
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
            var vectors = services.embed(owner,provider,target,texts);
            if(audit!=null) {
                audit.put("embedMs",ChatAudit.ms(embedStart));
                audit.put("embedded",batch.size());
            }
            stage="vector";
            var writes=new ArrayList<PgMemoryStore.VectorRow>();
            for (int i=0; i<batch.size(); i++) {
                var s = batch.get(i);
                writes.add(new PgMemoryStore.VectorRow(s.factId(),s.version(),s.digest(),vectors.get(i+1)));
            }
            store.putAll(owner,provider,writes);
            var byKey = new HashMap<String,Source>();
            sources.forEach(s -> byKey.put(s.key(),s));
            var valid = new ArrayList<Hit>();
            long searchStart=System.nanoTime();
            var matches=store.nearest(owner,provider,keys,vectors.getFirst(),audit==null?policy.topK():Math.max(8,policy.topK()+3));
            if(audit!=null) audit.put("searchMs",ChatAudit.ms(searchStart));
            // Recheck after model I/O. A paused, edited or deleted fact cannot be returned.
            var current=new HashMap<Long,Integer>();
            if(!matches.isEmpty()) {
                var params=new ArrayList<Object>(List.of(owner,provider,Boolean.TRUE.equals(input.inventory())));
                matches.forEach(m->params.add(byKey.get(m.key()).factId()));
                db.query("""
                        SELECT id,version FROM assistant_facts WHERE owner_id=? AND provider=? AND state='active'
                        AND (inventory=false OR ?=true) AND id IN (
                        """+String.join(",",Collections.nCopies(matches.size(),"?"))+")",
                        (org.springframework.jdbc.core.RowCallbackHandler) r->{current.put(r.getLong(1),r.getInt(2));},
                        params.toArray());
            }
            int rank=0;
            for (var match : matches) {
                var s = byKey.get(match.key());
                rank++;
                if (!Objects.equals(current.get(s.factId()),s.version())) {
                    if(audit!=null) audit.candidate(s.session(),s.ordinal(),match.score(),"changed");
                    continue;
                }
                if(audit!=null) audit.sample(s.session(),s.ordinal(),s.text());
                if(match.score()<policy.threshold() || rank>policy.topK()) {
                    if(audit!=null) audit.candidate(s.session(),s.ordinal(),match.score(),
                            match.score()<policy.threshold()?"threshold":"rank");
                } else valid.add(new Hit(s.session(),s.text(),match.score(),s.ordinal()));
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
