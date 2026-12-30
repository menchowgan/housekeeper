package com.housekeeper.controller;

import com.housekeeper.services.*;
import com.housekeeper.services.ServerPlugin.Permission;
import tools.jackson.databind.JsonNode;
import com.housekeeper.services.PluginEvent.Topic;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.MEMBER)
@RequestMapping("/api/plugins")
public class PluginController {
    public record Settings(@NotNull Boolean enabled,@NotNull Set<@NotNull Topic> topics,
            @Size(max=32) Set<@NotNull Permission> grants,
            @Size(max=32) Map<@Pattern(regexp="[a-zA-Z][a-zA-Z0-9]{0,47}") String,@NotNull JsonNode> options,
            @PositiveOrZero Long revision) {}
    private final CurrentAccount account;
    private final PluginRegistry registry;

    public PluginController(CurrentAccount account,PluginRegistry registry) {
        this.account=account;
        this.registry=registry;
    }

    @GetMapping
    public List<PluginRegistry.Status> list() { return registry.list(account.id()); }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void configure(@PathVariable String id,@Valid @RequestBody Settings settings) {
        registry.configure(account.id(),id,settings.enabled(),settings.topics(),settings.grants(),settings.options(),settings.revision());
    }

    @GetMapping("/{id}/runs")
    public List<PluginRegistry.Run> runs(@PathVariable String id) { return registry.runs(account.id(),id); }

    @DeleteMapping("/{id}/runs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable String id) { registry.clear(account.id(),id); }
}
