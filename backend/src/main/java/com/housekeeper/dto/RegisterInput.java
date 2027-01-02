package com.housekeeper.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterInput(
    @NotBlank @Size(max = 64) String username,
    @NotBlank @StrongPassword String password
) {
    public RegisterInput {
        if (username != null) username = username.strip();
    }
}
