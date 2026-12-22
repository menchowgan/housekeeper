package com.housekeeper.model;

import java.time.LocalDateTime;

public record Room(long id, String name, String description, String imageUrl,
                   LocalDateTime createdAt, LocalDateTime updatedAt) {}
