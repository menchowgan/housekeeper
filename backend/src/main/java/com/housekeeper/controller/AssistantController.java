package com.housekeeper.controller;

import static com.housekeeper.services.PluginEvent.Kind.*;
import com.housekeeper.dto.*;
import jakarta.validation.constraints.*;
import com.housekeeper.model.ModelConfig;
import com.housekeeper.services.*;
import jakarta.validation.Valid;
import java.util.Map;
import java.io.*;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.*;

@RestController
@Access(Access.Level.MEMBER)
@RequestMapping("/api/assistant")
public class AssistantController {
    private final PluginEvents events;
    private final ObjectMapper json;
    private final CurrentAccount account;
    private final MemoryServices services;
    private final AssistantService assistant;

    public AssistantController(CurrentAccount account, AssistantService assistant, ObjectMapper json, MemoryServices services, PluginEvents events) {
        this.events = events;
        this.services=services;
        this.json = json;
        this.account = account;
        this.assistant = assistant;
    }

    @PostMapping("/settings/memory/{kind}/{action}")
    MemoryServices.Probe probe(@PathVariable String kind,@PathVariable String action,
                               @RequestParam String provider,@Valid @RequestBody MemoryInput input) {
        long owner=account.id();
        if(!action.equals("models") && !action.equals("test")) throw new ModelCatalog.InvalidModel();
        if(!assistant.settings(owner).provider().equals(provider)) throw new AssistantService.SelectionChanged();
        return services.probe(owner,provider,kind,input,action.equals("models"));
    }

    record Trial(@NotBlank @Size(max=16000) String question,boolean inventory,@NotNull @Valid ContextPolicy policy) {}

    @PutMapping("/context")
    ContextPolicy saveContext(@RequestParam String provider,@Valid @RequestBody ContextPolicy policy) {
        return assistant.savePolicy(account.id(),provider,policy);
    }

    @PostMapping("/context/test")
    Map<String,Object> test(@RequestParam String provider,@Valid @RequestBody Trial trial) {
        return assistant.testRecall(account.id(),provider,trial.question(),trial.inventory(),trial.policy());
    }

    record PromptUpdate(@NotNull @PositiveOrZero Long revision,@NotNull @Valid PromptSettings.Texts current) {}

    @GetMapping("/prompts")
    PromptSettings.View prompts(@RequestParam String provider) {
        return assistant.prompts(account.id(),provider);
    }

    @PutMapping("/prompts")
    PromptSettings.View savePrompts(@RequestParam String provider,@Valid @RequestBody PromptUpdate input) {
        return assistant.savePrompts(account.id(),provider,input.revision(),input.current());
    }

    @GetMapping("/settings")
    ModelConfig.View settings() {
        return assistant.settings(account.id());
    }

    @PutMapping("/settings")
    ModelConfig.View save(@Valid @RequestBody SettingsInput input) {
        return assistant.save(account.id(), input);
    }

    @PostMapping(value="/chat", headers="X-Chat-Stream=true")
    void stream(@Valid @RequestBody ChatInput input, HttpServletResponse response) throws IOException {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/x-ndjson");
        var out = response.getOutputStream();
        var audit=Boolean.TRUE.equals(input.debug())?new ChatAudit(json,input):null;
        try {
            var result = assistant.chat(account.id(), input, text -> {
                try {
                    write(out, Map.of("delta", text));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            },audit);
            write(out, Map.of("done", result));
            events.emit(REPLY_COMPLETED, 1);
        } catch (UncheckedIOException disconnected) {
            throw disconnected.getCause();
        } catch (RuntimeException failure) {
            if (!response.isCommitted()) {
                if(audit!=null) {
                    response.setHeader("X-Chat-Stage",audit.stage());
                    response.setHeader("X-Chat-Ms",Long.toString(audit.elapsed()));
                }
                response.resetBuffer();
                response.setContentType(null);
                throw failure;
            }
            write(out,audit==null?Map.of("error",true):Map.of("error",true,"stage",audit.stage(),"ms",audit.elapsed()));
        }
    }

    private void write(OutputStream out, Object event) throws IOException {
        out.write(json.writeValueAsBytes(event));
        out.write(10);
        out.flush();
    }

    @PostMapping("/chat")
    AssistantService.Reply chat(@Valid @RequestBody ChatInput input) {
        var reply = assistant.chat(account.id(), input);
        events.emit(REPLY_COMPLETED, 1);
        return reply;
    }
}
