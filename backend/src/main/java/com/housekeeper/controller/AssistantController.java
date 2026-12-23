package com.housekeeper.controller;

import com.housekeeper.dto.*;
import com.housekeeper.model.ModelConfig;
import com.housekeeper.services.*;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {
    private final CurrentAccount account;
    private final AssistantService assistant;

    public AssistantController(CurrentAccount account, AssistantService assistant) {
        this.account = account;
        this.assistant = assistant;
    }

    @GetMapping("/settings")
    ModelConfig.View settings() {
        return assistant.settings(account.id());
    }

    @PutMapping("/settings")
    ModelConfig.View save(@Valid @RequestBody SettingsInput input) {
        return assistant.save(account.id(), input);
    }

    @PostMapping("/chat")
    Map<String, String> chat(@Valid @RequestBody ChatInput input) {
        return Map.of("answer", assistant.chat(account.id(), input));
    }
}
