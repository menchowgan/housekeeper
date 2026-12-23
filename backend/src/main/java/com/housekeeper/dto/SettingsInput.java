package com.housekeeper.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record SettingsInput(
    @Size(max=1024) @Pattern(regexp="[!-~]*") String key, Boolean clearKey,
    @Positive int context,
    @NotNull @DecimalMin("0") @DecimalMax("2") @Digits(integer=1, fraction=3) BigDecimal temperature,
    @Positive int rounds
) {}
