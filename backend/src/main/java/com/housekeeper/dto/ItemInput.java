package com.housekeeper.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ItemInput(@NotBlank @Size(max = 100) String name,
                        @Size(max = 2000) String description,
                        @Size(max = 2048) String imageUrl,
                        @Positive Integer quantity, LocalDate expiresOn, @Positive Long roomId,
                        @Positive Long furnitureId) {
    public ItemInput {
        if (name != null) name = name.strip();
        if (quantity == null) quantity = 1;
    }
}
