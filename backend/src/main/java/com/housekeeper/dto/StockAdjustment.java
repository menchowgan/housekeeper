package com.housekeeper.dto;

import java.time.LocalDate;
import jakarta.validation.constraints.*;

public record StockAdjustment(@NotBlank String name, @Positive int previousQuantity,
        LocalDate previousExpiry, Long roomId, Long furnitureId,
        @PositiveOrZero int quantity, LocalDate expiresOn, @Positive Long version) {}
