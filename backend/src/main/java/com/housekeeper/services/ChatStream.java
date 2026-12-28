package com.housekeeper.services;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import tools.jackson.databind.*;

/** Reassemble one OpenAI-compatible model round before dispatching any tool calls. */
final class ChatStream {
    private final ObjectMapper json;
    private final Consumer<String> delta;
    private final StringBuilder text = new StringBuilder();
    private final Map<Integer, Call> calls = new TreeMap<>();
    private JsonNode usage;

    ChatStream(ObjectMapper json, Consumer<String> delta) {
        this.json = json;
        this.delta = delta;
    }

    private static class Call {
        String id = "";
        String name = "";
        final StringBuilder arguments = new StringBuilder();

        void append(JsonNode part) {
            if (part.hasNonNull("id")) id = part.get("id").asString();
            var function = part.path("function");
            if (function.hasNonNull("name")) name += function.get("name").asString();
            if (function.hasNonNull("arguments")) arguments.append(function.get("arguments").asString());
        }

        Object message() {
            return Map.of("id", id, "type", "function",
                    "function", Map.of("name", name, "arguments", arguments.toString()));
        }
    }

    JsonNode read(InputStream stream) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        for (String line; (line = reader.readLine()) != null;) {
            if (!line.startsWith("data:")) continue;
            var data = line.substring(5).strip();
            if (data.isEmpty()) continue;
            if (data.equals("[DONE]")) {
                var message = json.createObjectNode().put("role", "assistant").put("content", text.toString());
                if (!calls.isEmpty()) message.set("tool_calls", json.valueToTree(
                        calls.values().stream().map(Call::message).toList()));
                var response = json.createObjectNode();
                response.putArray("choices").addObject().set("message", message);
                if (usage != null) response.set("usage", usage);
                return response;
            }
            var chunk = json.readTree(data);
            if (chunk.hasNonNull("error")) throw new AssistantService.ProviderFailure();
            if (chunk.hasNonNull("usage")) usage = chunk.get("usage");
            var part = chunk.at("/choices/0/delta");
            if (part.path("content").isString()) {
                var token = part.get("content").asString();
                text.append(token);
                if (!token.isEmpty()) delta.accept(token);
            }
            for (var call : part.path("tool_calls")) {
                int index = call.path("index").asInt(0);
                if (index < 0 || index >= 4) throw new AssistantService.ProviderFailure();
                calls.computeIfAbsent(index, ignored -> new Call()).append(call);
            }
        }
        throw new AssistantService.ProviderFailure();
    }
}
