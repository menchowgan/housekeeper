package com.housekeeper.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

public record Item(long id, String name, String description, String imageUrl,
                   int quantity, LocalDate expiresOn, Long roomId, Long furnitureId, String furnitureName,
                   LocalDateTime createdAt, LocalDateTime updatedAt, long version) {
    public Long getRemainingDays() {
        if (expiresOn == null) return null;
        return ChronoUnit.DAYS.between(LocalDate.now(ZoneId.of("Asia/Shanghai")), expiresOn);
    }
}
