package com.housekeeper.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record StockEntry(@NotBlank @Size(max=100) String name, @NotNull @Positive Integer quantity,
                         LocalDate expiresOn, @Positive Long roomId, @Positive Long furnitureId) {
    @AssertTrue @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isLocated() { return roomId!=null || furnitureId!=null; }

    public ItemInput input() {
        return new ItemInput(name, null, null, quantity, expiresOn, roomId, furnitureId);
    }
}
