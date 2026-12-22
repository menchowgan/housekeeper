package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record FloorPlanInput(@NotBlank @Size(max=100) String name,
    @Size(max=500) String description, Boolean isDefault, @Positive Integer version) {}
