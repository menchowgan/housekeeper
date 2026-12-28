package com.housekeeper.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record ChatInput(@NotBlank @Size(max=16000) String question,
                        @NotNull @Size(max=50) List<@NotNull @Valid Turn> history,
                        Boolean inventory, Boolean memory, Boolean debug, @Size(max=32) String provider, @Size(max=128) String model) {
    public record Turn(@NotBlank @Size(max=16000) String question,
                       @NotBlank @Size(max=64000) String answer) {}
}
