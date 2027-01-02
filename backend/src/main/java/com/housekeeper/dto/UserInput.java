package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record UserInput(
    @NotBlank @Size(max = 64) String username,
    @Pattern(regexp = "ACTIVE|DISABLED") String status,
    @Pattern(regexp = "USER|ADMIN|MEMBER") String role,
    @StrongPassword String password
) {
    public UserInput {
        if (username != null) username = username.strip();
    }
}
