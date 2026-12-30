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
        independent.setTimeout(5);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (ServerPlugin p:plugins) {
            if (!p.id().matches("[a-z][a-z0-9-]{0,47}") || (p.topics().isEmpty() && !(p instanceof ServerPlugin.Tool))
                    || registered.putIfAbsent(p.id(),p)!=null)
                throw new IllegalStateException("Invalid or duplicate plugin: "+p.id());
        }
    }

    private ServerPlugin plugin(String id) {
        return ResourceNotFoundException.required(registered.get(id));
    }

    private record Snapshot(long expires,Map<String,Config> configs) {}
    private final Map<Long,Snapshot> cache=new LinkedHashMap<>(128,0.75f,true);
    private long generation;

    private Map<String,Config> subscriptions(long owner) {
        long version;
        long now=System.nanoTime();
        synchronized(cache) {
            var entry=cache.get(owner);
            if(entry!=null && entry.expires()>now) return entry.configs();
            version=generation;
        }
        var result=new HashMap<String,Config>();
        for(var p:registered.values()) result.put(p.id(),new Config(false,p.topics()));
        db.query("SELECT plugin_id,enabled,topics FROM plugin_settings WHERE owner_id=?",row->{
            var p=registered.get(row.getString(1));
            if(p==null) return;
            var names=Arrays.asList(row.getString(3).split(","));
            var topics=p.topics().stream().filter(t->names.contains(t.name())).collect(Collectors.toUnmodifiableSet());
            result.put(p.id(),new Config(row.getBoolean(2),topics));
        },owner);
        synchronized(cache) {
            if(version==generation) {
                cache.put(owner,new Snapshot(now+10_000_000_000L,result));
                if(cache.size()>1024) cache.remove(cache.keySet().iterator().next());
            }
        }
        return result;
    }

    public List<Status> list(long owner) {
        var settings=subscriptions(owner);
        return registered.values().stream().map(p->{
            Config c=settings.get(p.id());
            return new Status(p.id(),p.name(),p.description(),p.version(),p.topics(),c.enabled(),c.topics(),p.totals(owner));
        }).toList();
    }

    public boolean enabled(long owner, ServerPlugin.Tool tool) {
        return registered.containsKey(tool.id()) && subscriptions(owner).get(tool.id()).enabled();
    }

    public void configure(long owner,String id,boolean enabled,Set<Topic> topics) {
        if (!plugin(id).topics().containsAll(topics) || (topics.isEmpty() && !(plugin(id) instanceof ServerPlugin.Tool))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String names=topics.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        db.update("""
            INSERT INTO plugin_settings(owner_id,plugin_id,enabled,topics) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE enabled=?,topics=?
            """,owner,id,enabled,names,enabled,names);
        synchronized(cache) { generation++; cache.remove(owner); }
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

    // Enqueue in the publisher's transaction. Subscriptions apply at publication time.
    @org.springframework.context.event.EventListener
    public void dispatch(PluginEvent event) {
        var settings=subscriptions(event.owner());
        for(var p:registered.values()) {
            var c=settings.get(p.id());
            if(c.enabled() && c.topics().contains(event.kind().topic))
                db.update("""
                    INSERT INTO plugin_jobs(owner_id,plugin_id,event_kind,affected,available_ms)
                    VALUES(?,?,?,?,?)
                    """,event.owner(),p.id(),event.kind().name(),event.count(),System.currentTimeMillis());
        }
    }

    private record Job(long id,String plugin,PluginEvent event,int attempts) {}
    private final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=500)
    public void poll() {
        if(!busy.compareAndSet(false,true)) return;
        Thread.startVirtualThread(()->{
            try {
                var jobs=db.query("""
                    SELECT id,plugin_id,owner_id,event_kind,affected,attempts FROM plugin_jobs
                    WHERE available_ms<=? ORDER BY available_ms,id LIMIT 32
                    """,(r,n)->new Job(r.getLong(1),r.getString(2),
                        new PluginEvent(r.getLong(3),PluginEvent.Kind.valueOf(r.getString(4)),r.getInt(5)),
                        r.getInt(6)),System.currentTimeMillis());
                for(var job:jobs) deliver(job);
            } catch(RuntimeException unavailable) {
                log.warn("Plugin queue unavailable ({})",unavailable.getClass().getSimpleName());
            } finally { busy.set(false); }
        });
    }

    // The conditional delete claims a job. Rollback restores it along with all handler writes.
    private boolean claim(Job job) {
        return db.update("DELETE FROM plugin_jobs WHERE id=? AND attempts=?",job.id(),job.attempts())==1;
    }

    private void deliver(Job job) {
        var p=registered.get(job.plugin());
        try {
            independent.executeWithoutResult(tx->{
                if(!claim(job)) return;
                if(p==null) throw new IllegalStateException("Unknown plugin");
                p.handle(job.event());
                record(p.id(),job.event(),true);
            });
        } catch(RuntimeException failure) {
            log.warn("Plugin {} failed for {} ({})",job.plugin(),job.event().kind(),failure.getClass().getSimpleName());
            independent.executeWithoutResult(tx->{
                if(job.attempts()<2) {
                    db.update("""
                        UPDATE plugin_jobs SET attempts=attempts+1,available_ms=? WHERE id=? AND attempts=?
                        """,System.currentTimeMillis()+(500L<<job.attempts()),job.id(),job.attempts());
                } else if(claim(job)) record(job.plugin(),job.event(),false);
            });
        }
    }

    private void record(String plugin,PluginEvent event,boolean ok) {
        db.update("""
            INSERT INTO plugin_runs(owner_id,plugin_id,event_kind,affected,succeeded,recorded_ms)
            VALUES(?,?,?,?,?,?)
            """,event.owner(),plugin,event.kind().name(),event.count(),ok,System.currentTimeMillis());
        var cutoff=db.queryForList("""
            SELECT id FROM plugin_runs WHERE owner_id=? AND plugin_id=? ORDER BY id DESC LIMIT 1 OFFSET 100
            """,Long.class,event.owner(),plugin);
        if (!cutoff.isEmpty()) db.update("DELETE FROM plugin_runs WHERE owner_id=? AND plugin_id=? AND id<=?",
                event.owner(),plugin,cutoff.get(0));
    }
}
