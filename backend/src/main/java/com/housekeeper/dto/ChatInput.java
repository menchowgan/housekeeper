package com.housekeeper.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record ChatInput(@NotBlank @Size(max=16000) String question,
                        @NotNull @Size(max=60) List<@NotNull @Valid Turn> history,
                        Boolean inventory, Boolean memory, Boolean summarize, @Size(max=1600) String priorSummary, Boolean debug, @Size(max=32) String provider, @Size(max=128) String model, @Size(max=36) String sessionId, Boolean regenerate, @Valid Scope scope) {
    public record Scope(@NotNull @Pattern(regexp="room|furniture") String kind, @Positive long id) {
        public boolean furniture() { return "furniture".equals(kind); }
    }
    public record Turn(@NotBlank @Size(max=16000) String question,
                       @NotBlank @Size(max=64000) String answer) {}
}
