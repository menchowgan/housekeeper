package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record ScanInput(@NotNull Mode mode, @NotBlank @Size(max=40) String provider,
                        @NotBlank @Size(max=160) String model,
                        @NotNull @Pattern(regexp="zh-CN|fr|en") String language,
                        @NotBlank @Size(max=2800000) String image, @PositiveOrZero Long revision) {
    public enum Mode { RECEIPT, OBJECTS }
}
