package com.housekeeper.dto;

import com.housekeeper.model.FloorPlanElement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record FloorPlanLayoutInput(@Positive int version,
    @Min(320) @Max(5000) int canvasWidth, @Min(240) @Max(5000) int canvasHeight,
    @NotNull @Pattern(regexp="#[0-9a-fA-F]{6}") String backgroundColor,
    @Size(max=1500000) String backgroundImage,
    @NotNull @Size(max=500) List<@NotNull @Valid FloorPlanElement> elements) {}
