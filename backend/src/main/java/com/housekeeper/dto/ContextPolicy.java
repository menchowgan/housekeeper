package com.housekeeper.dto;

import jakarta.validation.constraints.*;

public record ContextPolicy(@NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer=1,fraction=4) Double threshold,
                            @Min(1) @Max(20) int topK, @Min(0) @Max(40) int memoryPct,
                            @Min(0) @Max(30) int summaryPct, @Min(5) @Max(50) int replyPct) {
    public static final ContextPolicy DEFAULT = new ContextPolicy(0.60,3,15,15,20);

    @com.fasterxml.jackson.annotation.JsonIgnore
    @AssertTrue
    public boolean isAllocationValid() { return memoryPct+summaryPct+replyPct<=80; }
    public int portion(int limit,int percent) { return (int)((long)limit*percent/100); }
}
