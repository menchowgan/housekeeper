package com.housekeeper.services;

import com.housekeeper.services.PluginEvent.Topic;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PluginRegistry {
    public record Status(String id,String name,String description,String version,Set<Topic> supported,boolean enabled,
                         Set<Topic> topics,Map<String,Long> totals) {}
    public record Run(long id,String kind,int count,boolean succeeded,long timestamp) {}
    private record Config(boolean enabled,Set<Topic> topics) {}
    private static final Logger log=LoggerFactory.getLogger(PluginRegistry.class);
    private final Map<String,ServerPlugin> registered=new LinkedHashMap<>();
    private final JdbcTemplate db;
    private final TransactionTemplate independent;

    public PluginRegistry(List<ServerPlugin> plugins,JdbcTemplate db,PlatformTransactionManager manager) {
        this.db=db;
        independent=new TransactionTemplate(manager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (ServerPlugin p:plugins) {
            if (!p.id().matches("[a-z][a-z0-9-]{0,47}") || p.topics().isEmpty()
                    || registered.putIfAbsent(p.id(),p)!=null)
                throw new IllegalStateException("Invalid or duplicate plugin: "+p.id());
        }
    }

    private ServerPlugin plugin(String id) {
        return ResourceNotFoundException.required(registered.get(id));
    }

    private Config config(long owner,ServerPlugin p,boolean lock) {
        var rows=db.query("SELECT enabled,topics FROM plugin_settings WHERE owner_id=? AND plugin_id=?"
                +(lock?" FOR UPDATE":""),(row,i)->{
            var names=Arrays.asList(row.getString(2).split(","));
            var topics=p.topics().stream().filter(t->names.contains(t.name())).collect(Collectors.toSet());
            return new Config(row.getBoolean(1),topics);
        },owner,p.id());
        return rows.isEmpty()?new Config(false,p.topics()):rows.get(0);
    }

    public List<Status> list(long owner) {
        return registered.values().stream().map(p->{
            Config c=config(owner,p,false);
            return new Status(p.id(),p.name(),p.description(),p.version(),p.topics(),c.enabled(),c.topics(),p.totals(owner));
        }).toList();
    }

    public void configure(long owner,String id,boolean enabled,Set<Topic> topics) {
        if (!plugin(id).topics().containsAll(topics)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String names=topics.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        db.update("""
            INSERT INTO plugin_settings(owner_id,plugin_id,enabled,topics) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE enabled=?,topics=?
            """,owner,id,enabled,names,enabled,names);
    }

    public List<Run> runs(long owner,String id) {
        plugin(id);
        return db.query("""
            SELECT id,event_kind,affected,succeeded,recorded_ms FROM plugin_runs
            WHERE owner_id=? AND plugin_id=? ORDER BY id DESC LIMIT 100
            """,(row,i)->new Run(row.getLong(1),row.getString(2),row.getInt(3),row.getBoolean(4),
                row.getLong(5)),owner,id);
    }

    public void clear(long owner,String id) {
        plugin(id);
        db.update("DELETE FROM plugin_runs WHERE owner_id=? AND plugin_id=?",owner,id);
    }

    // Committed writes only. Non-transactional events (such as a completed chat) run immediately.
    @TransactionalEventListener(fallbackExecution=true)
    public void dispatch(PluginEvent event) {
        for (var p:registered.values()) {
            if (!p.topics().contains(event.kind().topic)) continue;
            try {
                independent.executeWithoutResult(tx -> {
                    var c=config(event.owner(),p,true);
                    if (!c.enabled() || !c.topics().contains(event.kind().topic)) return;
                    p.handle(event);
                    record(p,event,true);
                });
            } catch (RuntimeException failure) {
                log.warn("Plugin {} failed for {} ({})",p.id(),event.kind(),failure.getClass().getSimpleName());
                try {
                    independent.executeWithoutResult(tx -> {
                        var c=config(event.owner(),p,true);
                        if (c.enabled() && c.topics().contains(event.kind().topic)) record(p,event,false);
                    });
                } catch (RuntimeException unavailable) {
                    log.warn("Could not record plugin failure for {}",p.id());
                }
            }
        }
    }

    private void record(ServerPlugin p,PluginEvent event,boolean ok) {
        db.update("""
            INSERT INTO plugin_runs(owner_id,plugin_id,event_kind,affected,succeeded,recorded_ms)
            VALUES(?,?,?,?,?,?)
            """,event.owner(),p.id(),event.kind().name(),event.count(),ok,System.currentTimeMillis());
        var cutoff=db.queryForList("""
            SELECT id FROM plugin_runs WHERE owner_id=? AND plugin_id=? ORDER BY id DESC LIMIT 1 OFFSET 100
            """,Long.class,event.owner(),p.id());
        if (!cutoff.isEmpty()) db.update("DELETE FROM plugin_runs WHERE owner_id=? AND plugin_id=? AND id<=?",
                event.owner(),p.id(),cutoff.get(0));
    }
}
