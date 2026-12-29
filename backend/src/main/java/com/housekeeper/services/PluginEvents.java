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
        if (count > 0) publisher.publishEvent(new PluginEvent(account.id(), kind, count));
    }
}
