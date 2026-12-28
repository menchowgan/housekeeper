package com.housekeeper.controller;

import com.housekeeper.dto.*;
import com.housekeeper.model.ModelConfig;
import com.housekeeper.services.*;
import jakarta.validation.Valid;
import java.util.Map;
import java.io.*;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {
    private final ObjectMapper json;
    private final CurrentAccount account;
    private final AssistantService assistant;

    public AssistantController(CurrentAccount account, AssistantService assistant, ObjectMapper json) {
        this.json = json;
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
        return assistant.chat(account.id(), input);
    }
}
