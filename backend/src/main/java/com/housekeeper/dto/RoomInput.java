package com.housekeeper.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RoomInput(@NotBlank @Size(max = 100) String name,
                        @Size(max = 2000) String description,
                        @Size(max = 2048) String imageUrl) {
    public RoomInput {
        if (name != null) name = name.strip();
    }
}
