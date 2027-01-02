package com.housekeeper.services;

import java.util.Map;
import java.util.Set;

public interface ServerPlugin {
    enum Permission { EVENT_COUNTS, INVENTORY_READ, PLAN_READ }
    record Option(int min,int max,int initial) {
        public Option {
            if(initial<min || initial>max) throw new IllegalArgumentException("Invalid default");
        }
    }
    record State(boolean enabled,Set<PluginEvent.Topic> topics,Set<Permission> grants,
                 Map<String,Integer> options,long revision) {}

    default Set<Permission> permissions() { return Set.of(Permission.EVENT_COUNTS); }
    default Map<String,Option> options() { return Map.of(); }
    // Called on the publisher path: pure, in-memory filtering only.
    default boolean accepts(PluginEvent event,State state) { return true; }
    default void onEnable(long owner,State state) {}
    default void onDisable(long owner,State previous) {}
    default void onConfigure(long owner,State previous,State next) {}

    // Request-driven tools do not subscribe to asynchronous events.
    interface OnDemand extends ServerPlugin {
        @Override Set<Permission> permissions();
        default Set<PluginEvent.Topic> topics() { return Set.of(); }
        default void handle(PluginEvent event) { throw new UnsupportedOperationException(); }
    }

    interface InventoryPrompt extends OnDemand {
        boolean matches(String question);
        record Context(String instructions,String data) {}
        Context prompt(long family, com.housekeeper.dto.ChatInput.Scope scope, tools.jackson.databind.ObjectMapper json);
    }

    interface Tool extends OnDemand {
        java.util.List<Object> definitions();
        ToolRegistry.Result execute(String name,String arguments,ToolRegistry.Context context);
        default String instructions() { return ""; }
        default boolean handlesScope() { return false; }
        default String scopePrompt(long owner,com.housekeeper.dto.ChatInput.Scope scope,tools.jackson.databind.ObjectMapper json) { return null; }
    }
    String id();
    String version();
    default String name() { return id(); }
    default String description() { return ""; }
    Set<PluginEvent.Topic> topics();
    void handle(PluginEvent event);
    default Map<String,Long> totals(long owner) { return Map.of(); }
}
