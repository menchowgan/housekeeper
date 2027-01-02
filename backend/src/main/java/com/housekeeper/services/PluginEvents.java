package com.housekeeper.services;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class PluginEvents {
    private final ApplicationEventPublisher publisher;
    private final CurrentAccount account;

    private final java.util.List<FamilyPlugin> household;

    public void added(PluginEvent.Kind kind, java.util.Collection<Long> ids) {
        household.forEach(plugin->plugin.added(kind,ids));
    }

    public Runnable beforeRelocation(FamilyPlugin.Location source, java.util.Collection<Long> ids) {
        if(ids.isEmpty()) return ()->{};
        var actions=household.stream().map(plugin->plugin.beforeRelocation(source,ids)).toList();
        return ()->actions.forEach(Runnable::run);
    }

    public Runnable beforeChange(PluginEvent.Kind kind, java.util.Collection<Long> ids) {
        var actions=household.stream().map(plugin->plugin.beforeChange(kind,ids)).toList();
        return ()->actions.forEach(Runnable::run);
    }

    public PluginEvents(ApplicationEventPublisher publisher, CurrentAccount account, java.util.List<FamilyPlugin> household) {
        this.household=household;
        this.publisher = publisher;
        this.account = account;
    }

    public void locationsChanged() {
        publisher.publishEvent(new StockStream.Change(account.familyId(),true));
    }

    public void emit(PluginEvent.Kind kind, int count) {
        if (count>0 && kind.topic==PluginEvent.Topic.STOCK)
            publisher.publishEvent(new StockStream.Change(account.familyId(),false));
        if (count>0 && kind.topic==PluginEvent.Topic.ROOMS) locationsChanged();
        if (count <= 0 || !account.memberOrAdmin()) return;
        try {
            publisher.publishEvent(new PluginEvent(account.id(), kind, count));
        } catch (org.springframework.dao.DataAccessException unavailable) {
            // A completed chat has already been streamed and cannot be rolled back.
            if (kind != PluginEvent.Kind.REPLY_COMPLETED) throw unavailable;
            org.slf4j.LoggerFactory.getLogger(PluginEvents.class).warn("Could not enqueue completed reply");
        }
    }
}
