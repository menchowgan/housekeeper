package com.housekeeper.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ItemInput(@NotBlank @Size(max = 100) String name,
                        @Size(max = 2000) String description,
                        @Size(max = 2048) String imageUrl,
                        @Positive Integer quantity, LocalDate expiresOn, @Positive Long roomId,
                        @Positive Long furnitureId, @Positive Long version) {
    public ItemInput(String name,String description,String imageUrl,Integer quantity,LocalDate expiresOn,Long roomId,Long furnitureId) {
        this(name,description,imageUrl,quantity,expiresOn,roomId,furnitureId,null);
    }
    public ItemInput {
        if (name != null) name = name.strip();
        if (quantity == null) quantity = 1;
    }
}
