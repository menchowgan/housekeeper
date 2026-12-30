package com.housekeeper.services;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class PluginEvents {
    private final ApplicationEventPublisher publisher;
    private final CurrentAccount account;

    public PluginEvents(ApplicationEventPublisher publisher, CurrentAccount account) {
        this.publisher = publisher;
        this.account = account;
    }

    public void emit(PluginEvent.Kind kind, int count) {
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
