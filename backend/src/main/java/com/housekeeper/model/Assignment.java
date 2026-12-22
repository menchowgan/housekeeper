package com.housekeeper.model;

import java.time.LocalDateTime;

public record Assignment(long itemId, long roomId, LocalDateTime createdAt, LocalDateTime updatedAt) {}
