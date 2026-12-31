package com.housekeeper.model;

import jakarta.validation.constraints.*;

public record FloorPlanElement(
    @Positive Long roomId,
    @NotNull @Pattern(regexp="ROOM|CORRIDOR|DOOR|WINDOW|WALL|FURNITURE|TEXT") String elementType,
    @Min(0) @Max(5000) int x, @Min(0) @Max(5000) int y,
    @Positive @Max(5000) int width, @Positive @Max(5000) int height,
    @NotNull @Pattern(regexp="#[0-9a-fA-F]{6}") String fillColor,
    @NotNull @Pattern(regexp="#[0-9a-fA-F]{6}") String borderColor,
    @Size(max=100) String label, @Size(max=2048) String points, @Positive Long furnitureId,
    @Pattern(regexp="SOFA|BED|DINING|DESK|CABINET|COFFEE|PLANT|LAMP") String furnitureStyle,
    @Min(0) @Max(3) Integer quarterTurns,
    @Pattern(regexp="TILE|OAK|WALNUT|PARQUET|TERRAZZO") String floorMaterial
) {}
