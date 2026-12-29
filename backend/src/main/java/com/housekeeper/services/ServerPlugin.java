package com.housekeeper.services;

import java.util.Map;
import java.util.Set;

public interface ServerPlugin {
    String id();
    String version();
    default String name() { return id(); }
    default String description() { return ""; }
    Set<PluginEvent.Topic> topics();
    void handle(PluginEvent event);
    default Map<String,Long> totals(long owner) { return Map.of(); }
}
