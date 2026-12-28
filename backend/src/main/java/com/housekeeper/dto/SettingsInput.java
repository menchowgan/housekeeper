package com.housekeeper.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record SettingsInput(
    @Size(max=1024) @Pattern(regexp="[!-~]*") String key, Boolean clearKey,
    @Positive int context,
    @NotNull @DecimalMin("0") @DecimalMax("2") @Digits(integer=1, fraction=3) BigDecimal temperature,
    @Size(max=32) String provider, @Size(max=128) String model,
    @Positive int rounds, com.housekeeper.model.ModelConfig.Tasks tasks,
    @Size(max=2) java.util.Map<String,@NotNull @jakarta.validation.Valid MemoryInput> services
) {}
