package com.housekeeper.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record StockEntry(@NotBlank @Size(max=100) String name, @NotNull @Positive Integer quantity,
                         LocalDate expiresOn, @NotNull @Positive Long roomId, @Positive Long furnitureId) {
    public ItemInput input() {
        return new ItemInput(name, null, null, quantity, expiresOn, roomId, furnitureId);
    }
}
