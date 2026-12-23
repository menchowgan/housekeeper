package com.housekeeper.model;

import java.math.BigDecimal;

public record ModelConfig(String apiKey, int maxContext, BigDecimal temperature, int compressionRounds) {
    public record View(boolean hasKey, int context, BigDecimal temperature, int rounds, String model, String host) {}
}
