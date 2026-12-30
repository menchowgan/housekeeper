package com.housekeeper.services;

import java.util.Map;
import java.util.Set;

public interface ServerPlugin {
    // Request-driven tools do not subscribe to asynchronous events.
    interface Tool extends ServerPlugin {
        default Set<PluginEvent.Topic> topics() { return Set.of(); }
        default void handle(PluginEvent event) { throw new UnsupportedOperationException(); }
    }
    String id();
    String version();
    default String name() { return id(); }
    default String description() { return ""; }
    Set<PluginEvent.Topic> topics();
    void handle(PluginEvent event);
    default Map<String,Long> totals(long owner) { return Map.of(); }
}
