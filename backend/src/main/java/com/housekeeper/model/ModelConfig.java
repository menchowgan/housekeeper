package com.housekeeper.model;

import java.math.BigDecimal;
import java.util.List;

public record ModelConfig(String apiKey, int maxContext, BigDecimal temperature, int compressionRounds) {
    public record Profile(String provider, String model, String apiKey, boolean selected) {}
    public record Option(String id, String host, List<String> models, String model, boolean hasKey,
                         List<String> fixedTemperature) {}
    public record View(boolean hasKey, int context, BigDecimal temperature, int rounds, String model,
                       String host, String provider, List<Option> providers) {}
}
