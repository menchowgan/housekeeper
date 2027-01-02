package com.housekeeper.services;

import com.housekeeper.services.PluginEvent.Topic;
import com.housekeeper.services.ServerPlugin.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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
                         Set<Topic> topics,Map<String,Long> totals,Set<Permission> permissions,
                         Set<Permission> grants,Map<String,Option> fields,Map<String,Integer> options,long revision) {}
    public record Run(long id,String kind,int count,boolean succeeded,long timestamp) {}
    private final ObjectMapper json;
    private static final Logger log=LoggerFactory.getLogger(PluginRegistry.class);
    private final Map<String,ServerPlugin> registered=new LinkedHashMap<>();
    private final JdbcTemplate db;
    private final TransactionTemplate independent;

    public PluginRegistry(List<ServerPlugin> plugins,JdbcTemplate db,PlatformTransactionManager manager,ObjectMapper json) {
        this.json=json;
        this.db=db;
        independent=new TransactionTemplate(manager);
        independent.setTimeout(5);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (ServerPlugin p:plugins) {
            if (p.options().size()>32 || p.options().keySet().stream().anyMatch(key->!key.matches("[a-zA-Z][a-zA-Z0-9]{0,47}"))
                    || !p.id().matches("[a-z][a-z0-9-]{0,47}") || (p.topics().isEmpty() && !(p instanceof OnDemand))
                    || p.permissions().isEmpty() || (!(p instanceof OnDemand) && !p.permissions().contains(Permission.EVENT_COUNTS))
                    || registered.putIfAbsent(p.id(),p)!=null)
                throw new IllegalStateException("Invalid or duplicate plugin: "+p.id());
        }
    }

    ServerPlugin.InventoryPrompt matchingPrompt(long owner,String question) {
        for (var plugin:registered.values()) {
            if (plugin instanceof InventoryPrompt p && p.matches(question) && load(owner).get(p.id()).enabled())
                return p;
        }
        return null;
    }

    private ServerPlugin plugin(String id) {
        return ResourceNotFoundException.required(registered.get(id));
    }

    private record Snapshot(long expires,Map<String,State> configs) {}
    private final Map<Long,Snapshot> cache=new LinkedHashMap<>(128,0.75f,true);
    private long generation;

    private Map<String,State> subscriptions(long owner) {
        long version;
        long now=System.nanoTime();
        synchronized(cache) {
            var entry=cache.get(owner);
            if(entry!=null && entry.expires()>now) return entry.configs();
            version=generation;
        }
        var result=load(owner);
        synchronized(cache) {
            if(version==generation) {
                cache.put(owner,new Snapshot(now+10_000_000_000L,result));
                if(cache.size()>1024) cache.remove(cache.keySet().iterator().next());
            }
        }
        return result;
    }

    private Map<String,Integer> defaults(ServerPlugin p) {
        var values=new TreeMap<String,Integer>();
        p.options().forEach((key,field)->values.put(key,field.initial()));
        return values;
    }

    // Only the capabilities shipped before explicit grants existed can be grandfathered.
    private Set<Permission> legacy(String id) {
        return switch(id) {
            case "activity" -> Set.of(Permission.EVENT_COUNTS);
            case "space" -> Set.of(Permission.INVENTORY_READ,Permission.PLAN_READ);
            default -> Set.of();
        };
    }

    Map<String,State> load(long owner) {
        var result=new HashMap<String,State>();
        for(var p:registered.values())
            result.put(p.id(),new State(false,Set.copyOf(p.topics()),Set.of(),Map.copyOf(defaults(p)),0));
        db.query("""
            SELECT s.plugin_id,s.enabled,s.topics,c.permissions,c.options_json,c.revision
            FROM plugin_settings s JOIN users u ON u.id=s.owner_id AND u.status='ACTIVE'
            JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id AND r.code IN ('ADMIN','MEMBER')
            LEFT JOIN plugin_preferences c
              ON c.owner_id=s.owner_id AND c.plugin_id=s.plugin_id WHERE s.owner_id=?
            """,row->{
            var p=registered.get(row.getString(1));
            if(p==null) return;
            var names=Arrays.asList(row.getString(3).split(","));
            var topics=p.topics().stream().filter(t->names.contains(t.name())).collect(Collectors.toUnmodifiableSet());
            String stored=row.getString(4);
            Set<Permission> grants;
            if(stored==null) grants=row.getBoolean(2)?legacy(p.id()):Set.of();
            else {
                var allowed=Arrays.asList(stored.split(","));
                grants=p.permissions().stream().filter(g->allowed.contains(g.name())).collect(Collectors.toUnmodifiableSet());
            }
            var options=defaults(p);
            if(row.getString(5)!=null) {
                var saved=json.readTree(row.getString(5));
                p.options().forEach((key,field)->{
                    var value=saved.path(key);
                    if(value.isIntegralNumber() && value.canConvertToInt() && value.asInt()>=field.min() && value.asInt()<=field.max())
                        options.put(key,value.asInt());
                });
            }
            result.put(p.id(),new State(row.getBoolean(2) && grants.containsAll(p.permissions()),topics,
                    grants,Map.copyOf(options),row.getLong(6)));
        },owner);
        return Map.copyOf(result);
    }

    public List<Status> list(long owner) {
        var settings=load(owner);
        return registered.values().stream().map(p->{
            State c=settings.get(p.id());
            return new Status(p.id(),p.name(),p.description(),p.version(),p.topics(),c.enabled(),c.topics(),p.totals(owner),
                    p.permissions(),c.grants(),p.options(),c.options(),c.revision());
        }).toList();
    }

    private String names(Set<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    @Transactional
    public void configure(long owner,String id,boolean enabled,Set<Topic> topics,Set<Permission> grants,
                          Map<String,JsonNode> options,Long revision) {
        var p=plugin(id);
        if (!p.topics().containsAll(topics) || (topics.isEmpty() && !(p instanceof OnDemand)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // Serialize first-time setup too, when there is no settings row yet.
        if(db.queryForList("""
                SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id=u.id
                WHERE u.id=? AND u.status='ACTIVE' AND ur.role_id IN
                  (SELECT id FROM roles WHERE code IN ('ADMIN','MEMBER')) FOR UPDATE
                """,Long.class,owner).isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var old=load(owner).get(id);
        if(revision!=null && revision!=old.revision()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var accepted=grants==null?old.grants():Set.copyOf(grants);
        if(!p.permissions().containsAll(accepted) || (enabled && !accepted.containsAll(p.permissions())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var values=new TreeMap<>(old.options());
        if(options!=null) options.forEach((key,value)->{
            var field=p.options().get(key);
            if(field==null || value==null || !value.isIntegralNumber() || !value.canConvertToInt()
                    || value.asInt()<field.min() || value.asInt()>field.max())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            values.put(key,value.asInt());
        });
        var next=new State(enabled,Set.copyOf(topics),accepted,Map.copyOf(values),old.revision()+1);
        if(old.enabled()==enabled && old.topics().equals(topics) && old.options().equals(values)
                && old.grants().equals(accepted)) return;
        String names=names(topics);
        db.update("""
            INSERT INTO plugin_settings(owner_id,plugin_id,enabled,topics) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE enabled=?,topics=?
            """,owner,id,enabled,names,enabled,names);
        String permissions=names(accepted), data=json.writeValueAsString(values);
        db.update("""
            INSERT INTO plugin_preferences(owner_id,plugin_id,permissions,options_json,revision) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE permissions=?,options_json=?,revision=?
            """,owner,id,permissions,data,next.revision(),permissions,data,next.revision());
        if(!old.options().equals(values) || !old.topics().equals(topics) || !old.grants().equals(accepted))
            p.onConfigure(owner,old,next);
        if(old.enabled() && !enabled) p.onDisable(owner,old);
        if(!old.enabled() && enabled) p.onEnable(owner,next);
        if(!enabled) db.update("DELETE FROM plugin_jobs WHERE owner_id=? AND plugin_id=?",owner,id);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() {
                synchronized(cache) { generation++; cache.remove(owner); }
            }
        });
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

    // Check subscriptions at publication and recheck current grants before delivery.
    @org.springframework.context.event.EventListener
    public void dispatch(PluginEvent event) {
        var settings=subscriptions(event.owner());
        for(var p:registered.values()) {
            var c=settings.get(p.id());
            if(c.enabled() && c.topics().contains(event.kind().topic) && p.accepts(event,c))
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
                var state=load(job.event().owner()).get(p.id());
                if(!state.enabled() || !state.topics().contains(job.event().kind().topic) || !p.accepts(job.event(),state)) return;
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
