package com.housekeeper.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.housekeeper.services.MemoryServices;

public record ModelConfig(String apiKey, int maxContext, BigDecimal temperature, int compressionRounds) {
    public record Profile(String provider, String model, String apiKey, boolean selected) {}
    public record Tasks(String summary, String inventory, String extraction, String embedding) {
        public String summaryOr(String main) { return summary.isEmpty() ? main : summary; }
        public String inventoryOr(String main) { return inventory.isEmpty() ? main : inventory; }
    }
    public record Option(String id, String host, List<String> models, String model, boolean hasKey,
                         List<String> fixedTemperature, Tasks tasks, Map<String,MemoryServices.View> services) {}
    public record View(boolean hasKey, int context, BigDecimal temperature, int rounds, String model,
                       String host, String provider, List<Option> providers, String localFact, String defaultEmbedding, List<String> embeddings, Map<String,List<String>> memoryBases, com.housekeeper.dto.ContextPolicy policy) {}
}
