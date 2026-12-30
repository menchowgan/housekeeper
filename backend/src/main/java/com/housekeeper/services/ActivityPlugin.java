package com.housekeeper.services;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ActivityPlugin implements ServerPlugin {
    private final JdbcTemplate db;

    public ActivityPlugin(JdbcTemplate db) { this.db = db; }
    public String id() { return "activity"; }
    public String name() { return "Household activity"; }
    public String description() { return "Count changes to records in selected categories."; }
    public String version() { return "2.2.0"; }
    public Set<PluginEvent.Topic> topics() { return EnumSet.allOf(PluginEvent.Topic.class); }

    public Map<String,Option> options() { return Map.of("minAffected",new Option(1,100,1)); }
    public boolean accepts(PluginEvent event,State state) {
        return event.count()>=state.options().get("minAffected");
    }

    public void handle(PluginEvent event) {
        db.update("""
            INSERT INTO plugin_activity(owner_id,topic,affected) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE affected=affected+?
            """,event.owner(),event.kind().topic.name(),event.count(),event.count());
    }

    public Map<String,Long> totals(long owner) {
        Map<String,Long> totals=new TreeMap<>();
        db.query("SELECT topic,affected FROM plugin_activity WHERE owner_id=?",
                row -> { totals.put(row.getString(1),row.getLong(2)); },owner);
        return totals;
    }
}
