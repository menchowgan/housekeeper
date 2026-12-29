package com.housekeeper.services;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Independent pool. MySQL remains the authority for ownership and eligible source turns. */
@Service
@EnableScheduling
public class PgMemoryStore {
    private final HikariDataSource pool = new HikariDataSource();
    private final JdbcTemplate pg = new JdbcTemplate(pool);
    private final JdbcTemplate mysql;
    private final boolean configured;

    public PgMemoryStore(JdbcTemplate mysql, @Value("${HK_VECTOR_URL:}") String url,
                         @Value("${HK_VECTOR_PASSWORD:}") String password) {
        this.mysql = mysql;
        configured = !url.isBlank();
        if (!configured) return;
        pool.setJdbcUrl(url);
        pool.setUsername("hk_vector");
        pool.setPassword(password);
        pool.setMaximumPoolSize(4);
        pool.setMinimumIdle(0);
        pool.setConnectionTimeout(2500);
        pool.setInitializationFailTimeout(-1);
        pool.addDataSourceProperty("connectTimeout","2");
        pool.addDataSourceProperty("socketTimeout","5");
        pg.setQueryTimeout(4);
    }

    @PreDestroy
    void close() { pool.close(); }

    public record Match(String key, double score) {}
    private static final String KEY = "session_id || ':' || turn_no || ':' || digest";
    private static final String FILTER = " FROM chat_vectors WHERE owner_id=? AND provider=? AND (" + KEY + ") IN (";

    private static String placeholders(List<String> keys) {
        return String.join(",", Collections.nCopies(keys.size(), "?")) + ")";
    }

    Set<String> existing(long owner, String provider, List<String> keys) {
        if (!configured) throw new IllegalStateException("Missing vector database configuration");
        var params = new ArrayList<Object>(List.of(owner,provider));
        params.addAll(keys);
        return new HashSet<>(pg.queryForList("SELECT "+KEY+FILTER+placeholders(keys),String.class,params.toArray()));
    }

    void put(long owner, String provider, String session, int ordinal, String digest, String vector) {
        pg.update("""
                INSERT INTO chat_vectors(owner_id,provider,session_id,turn_no,digest,embedding)
                VALUES (?,?,?,?,?,CAST(? AS vector))
                ON CONFLICT (owner_id,provider,session_id,turn_no)
                DO UPDATE SET digest=excluded.digest,embedding=excluded.embedding
                """,owner,provider,session,ordinal,digest,vector);
    }

    List<Match> nearest(long owner, String provider, List<String> keys, String query, int limit) {
        var params = new ArrayList<Object>(List.of(query,owner,provider));
        params.addAll(keys);
        params.add(limit);
        // Exact cosine search over the bounded set of eligible turns; vectors never leave PostgreSQL.
        return pg.query("SELECT k, 1-distance FROM (SELECT "+KEY+" AS k, embedding <=> CAST(? AS vector) AS distance"
                +FILTER+placeholders(keys)+") ranked ORDER BY distance,k LIMIT ?",
                (rs,n) -> new Match(rs.getString(1),rs.getDouble(2)),params.toArray());
    }

    // Reuse the existing PostgreSQL key columns as (fact ID, version). Legacy session UUIDs
    // cannot collide with this namespace and are reclaimed by reconcile().
    static String factKey(long id) { return "fact-"+id; }

    void evictFacts(List<Long> ids) {
        if (!configured || ids.isEmpty()) return;
        var keys=ids.stream().map(PgMemoryStore::factKey).toList();
        try {
            pg.update("DELETE FROM chat_vectors WHERE session_id IN ("+placeholders(keys),keys.toArray());
        } catch (org.springframework.dao.DataAccessException unavailable) {
            org.slf4j.LoggerFactory.getLogger(PgMemoryStore.class).warn("Fact eviction deferred");
        }
    }

    public void evict(long owner,String session,int turn) {
        if (!configured) return;
        try {
            pg.update("DELETE FROM chat_vectors WHERE owner_id=? AND session_id=? AND turn_no=?",owner,session,turn);
        } catch (org.springframework.dao.DataAccessException unavailable) {
            org.slf4j.LoggerFactory.getLogger(PgMemoryStore.class).warn("Vector eviction deferred");
        }
    }

    public void remove(long owner, String session, int from) {
        if (!configured) return;
        try {
            if (session==null) pg.update("DELETE FROM chat_vectors WHERE owner_id=?",owner);
            else pg.update("DELETE FROM chat_vectors WHERE owner_id=? AND session_id=? AND turn_no>=?",owner,session,from);
        } catch (org.springframework.dao.DataAccessException unavailable) {
            org.slf4j.LoggerFactory.getLogger(PgMemoryStore.class).warn("Vector cleanup deferred");
        }
    }

    // Retry missed deletions after an outage, including writes racing with session removal.
    @Scheduled(initialDelay=60000, fixedDelay=900000)
    void reconcile() {
        if (!configured) return;
        record Key(long owner,String provider,String id,int version) {}
        var active=new HashSet<Key>();
        mysql.query("SELECT owner_id,provider,id,version FROM assistant_facts WHERE state='active'",
                (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                    active.add(new Key(r.getLong(1),r.getString(2),factKey(r.getLong(3)),r.getInt(4)));
                });
        var stale=pg.query("SELECT owner_id,provider,session_id,turn_no FROM chat_vectors",
                (r,n)->new Key(r.getLong(1),r.getString(2),r.getString(3),r.getInt(4)));
        stale.removeAll(active);
        for (var key:stale) evict(key.owner(),key.id(),key.version());
    }
}
