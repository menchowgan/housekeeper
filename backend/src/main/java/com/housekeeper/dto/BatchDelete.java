package com.housekeeper.dto;

import jakarta.validation.constraints.*;
import java.util.Set;

public record BatchDelete(@NotEmpty @Size(max=10000) Set<@NotNull @Positive Long> ids) {}
