package com.housekeeper.services;

import java.net.URI;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ModelCatalog {
    public record Provider(String id, URI endpoint, List<String> models) {
        public boolean supportsTemperature(String model) {
            return !model.startsWith("gpt-5") && !id.equals("gemini");
        }
    }

    public static class InvalidModel extends RuntimeException {}
    private final List<Provider> providers;
    private final Provider original;
    private final String originalModel;

    public ModelCatalog(@Value("${AI_ENDPOINT:https://api.openai.com/v1/chat/completions}") URI endpoint,
                        @Value("${AI_MODEL:gpt-5-mini}") String defaultModel) {
        URI openai = URI.create("https://api.openai.com/v1/chat/completions");
        List<String> gpt = new ArrayList<>(List.of("gpt-5-mini", "gpt-5-nano", "gpt-5.4"));
        if (endpoint.equals(openai) && !gpt.contains(defaultModel)) gpt.add(defaultModel);
        var entries = new ArrayList<>(List.of(
            new Provider("openai", openai, List.copyOf(gpt)),
            new Provider("deepseek", URI.create("https://api.deepseek.com/chat/completions"),
                    List.of("deepseek-flash", "deepseek-v4-pro")),
            new Provider("qwen", URI.create("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"),
                    List.of("qwen-plus", "qwen-flash", "qwen-max")),
            new Provider("gemini", URI.create("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"),
                    List.of("gemini-helium", "gemini-4-neon", "gemini-4-carbon"))
        ));
        if (!endpoint.equals(openai)) entries.addFirst(new Provider("custom", endpoint, List.of(defaultModel)));
        providers = List.copyOf(entries);
        original = providers.getFirst();
        originalModel = defaultModel;
    }

    public List<Provider> providers() { return providers; }
    public Provider original() { return original; }
    public String defaultModel(Provider provider) {
        return provider.equals(original) ? originalModel : provider.models().getFirst();
    }

    public Provider require(String id, String model) {
        if (id == null || model == null) throw new InvalidModel();
        return providers.stream().filter(p -> p.id().equals(id) && p.models().contains(model))
                .findFirst().orElseThrow(InvalidModel::new);
    }
}
