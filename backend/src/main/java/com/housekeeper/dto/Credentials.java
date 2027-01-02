package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record Credentials(@NotBlank @Size(max=64) String username,
                          @NotBlank @Size(max=128) String password) {
    public Credentials {
        if (username != null) username = username.strip();
    }
}
