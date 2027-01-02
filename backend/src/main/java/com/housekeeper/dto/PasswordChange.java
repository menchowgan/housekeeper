package com.housekeeper.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChange(
    @NotBlank @Size(max = 128) String currentPassword,
    @NotBlank @StrongPassword String newPassword
) {}
