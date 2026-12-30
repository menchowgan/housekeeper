package com.housekeeper.controller;

import com.housekeeper.services.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.MEMBER)
@RequestMapping("/api/assistant/presets")
public class PromptController {
    private final CurrentAccount account;
    private final AssistantService assistant;
    private final PromptLibrary library;

    public PromptController(CurrentAccount account,AssistantService assistant,PromptLibrary library) {
        this.account=account;
        this.assistant=assistant;
        this.library=library;
    }

    private long owner(String provider) {
        long id=account.id();
        assistant.checkProvider(id,provider);
        return id;
    }

    @GetMapping
    Map<String,Object> load(@RequestParam String provider) {
        return Map.of("book",library.read(owner(provider),provider),"template",library.template());
    }

    @PutMapping
    PromptLibrary.Book save(@RequestParam String provider,@Valid @RequestBody PromptLibrary.Book book) {
        return library.save(owner(provider),provider,book);
    }

    @GetMapping("/binding")
    PromptLibrary.Options options(@RequestParam String provider,@RequestParam(defaultValue="") String session) {
        return library.options(owner(provider),provider,session);
    }

    record Binding(@NotBlank @Size(max=36) String session,@NotNull @Size(max=48) String id) {}
    @PutMapping("/binding")
    PromptLibrary.Options bind(@RequestParam String provider,@Valid @RequestBody Binding input) {
        return library.bind(owner(provider),provider,input.session(),input.id());
    }

    record Trial(@NotNull @Valid PromptLibrary.Preset preset,@NotBlank @Size(max=16000) String question,
                 Boolean inventory,Boolean memory,Boolean retry) {}
    @PostMapping("/preview")
    Map<String,Object> preview(@RequestParam String provider,@Valid @RequestBody Trial trial) {
        PromptLibrary.validate(trial.preset());
        return assistant.preview(owner(provider),provider,trial.preset(),trial.question(),Boolean.TRUE.equals(trial.inventory()),Boolean.TRUE.equals(trial.memory()),Boolean.TRUE.equals(trial.retry()));
    }
}
