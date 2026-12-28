package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record MemoryInput(@NotNull @Pattern(regexp="default|ollama|openai") String type,
                          @NotNull @Size(max=512) String url, @NotNull @Size(max=128) String model,
                          @Size(max=1024) @Pattern(regexp="[!-~]*") String key, boolean clearKey) {
    @Override public String toString() { return "MemoryInput[redacted]"; }
}
