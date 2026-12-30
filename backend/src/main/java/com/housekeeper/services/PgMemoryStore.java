package com.housekeeper.services;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

    PerformanceMonitor.Pool poolStatus() { return configured ? PerformanceMonitor.pool(pool) : null; }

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

    record VectorRow(long factId,int version,String digest,String vector) {}

    void putAll(long owner,String provider,List<VectorRow> rows) {
        if(rows.isEmpty()) return;
        var params=new ArrayList<Object>();
        for(var row:rows) Collections.addAll(params,owner,provider,factKey(row.factId()),row.version(),row.digest(),row.vector());
        var values=String.join(",",Collections.nCopies(rows.size(),"(?,?,?,?,?,CAST(? AS vector))"));
        pg.update("INSERT INTO chat_vectors(owner_id,provider,session_id,turn_no,digest,embedding) VALUES "+values+"""
                 ON CONFLICT (owner_id,provider,session_id,turn_no)
                 DO UPDATE SET digest=excluded.digest,embedding=excluded.embedding
                """,params.toArray());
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

    // Release MySQL row locks before accessing the independent PostgreSQL pool.
    private void afterCommit(Runnable cleanup) {
        if(!TransactionSynchronizationManager.isSynchronizationActive()) {
            cleanup.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { cleanup.run(); }
        });
    }

    void evictFacts(long owner,List<Long> ids) {
        if (!configured || ids.isEmpty()) return;
        afterCommit(()->{
            try {
                for(int start=0;start<ids.size();start+=PAGE) {
                    var keys=ids.subList(start,Math.min(start+PAGE,ids.size())).stream()
                            .map(PgMemoryStore::factKey).toList();
                    var params=new ArrayList<Object>();
                    params.add(owner);
                    params.addAll(keys);
                    pg.update("DELETE FROM chat_vectors WHERE owner_id=? AND session_id IN ("+
                            placeholders(keys),params.toArray());
                }
            } catch (org.springframework.dao.DataAccessException unavailable) {
                org.slf4j.LoggerFactory.getLogger(PgMemoryStore.class).warn("Fact eviction deferred");
            }
        });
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
        afterCommit(()->removeCommitted(owner,session,from));
    }

    private void removeCommitted(long owner,String session,int from) {
        try {
            if (session==null) pg.update("DELETE FROM chat_vectors WHERE owner_id=?",owner);
            else pg.update("DELETE FROM chat_vectors WHERE owner_id=? AND session_id=? AND turn_no>=?",owner,session,from);
        } catch (org.springframework.dao.DataAccessException unavailable) {
            org.slf4j.LoggerFactory.getLogger(PgMemoryStore.class).warn("Vector cleanup deferred");
        }
    }

    private record Key(long owner,String provider,String id,int version) {}
    private static final int PAGE=256;
    private Key cursor;

    // Bound work per run and resume in primary-key order. Legacy UUIDs never match fact IDs.
    @Scheduled(initialDelay=60000, fixedDelay=900000)
    synchronized void reconcile() {
        if (!configured) return;
        for(int page=0;page<16;page++) {
            String columns="(owner_id,provider,session_id,turn_no)";
            var args=cursor==null?new Object[0]:new Object[]{cursor.owner(),cursor.provider(),cursor.id(),cursor.version()};
            var keys=pg.query("SELECT owner_id,provider,session_id,turn_no FROM chat_vectors "
                    +(cursor==null?"":"WHERE "+columns+"> (?,?,?,?) ")
                    +"ORDER BY owner_id,provider,session_id,turn_no LIMIT "+PAGE,
                    (r,n)->new Key(r.getLong(1),r.getString(2),r.getString(3),r.getInt(4)),args);
            var ids=new ArrayList<Long>();
            for(var key:keys) {
                if(!key.id().startsWith("fact-")) continue;
                try { ids.add(Long.parseLong(key.id().substring(5))); }
                catch(NumberFormatException ignored) { /* obsolete key */ }
            }
            var stale=new LinkedHashSet<>(keys);
            if(!ids.isEmpty()) mysql.query("""
                    SELECT owner_id,provider,id,version FROM assistant_facts WHERE state='active' AND id IN (
                    """+String.join(",",Collections.nCopies(ids.size(),"?"))+")",
                    (org.springframework.jdbc.core.RowCallbackHandler) r->{
                        stale.remove(new Key(r.getLong(1),r.getString(2),factKey(r.getLong(3)),r.getInt(4)));
                    },ids.toArray());
            if(!stale.isEmpty()) {
                var params=new ArrayList<Object>();
                for(var k:stale) Collections.addAll(params,k.owner(),k.provider(),k.id(),k.version());
                pg.update("DELETE FROM chat_vectors WHERE "+columns+" IN ("+
                        String.join(",",Collections.nCopies(stale.size(),"(?,?,?,?)"))+")",params.toArray());
            }
            if(keys.size()<PAGE) { cursor=null; return; }
            cursor=keys.getLast();
        }
    }
}
