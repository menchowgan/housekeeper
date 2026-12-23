package com.housekeeper.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.LocalDateTime;

public record User(long id, String username, String status, String role,
                   LocalDateTime createdAt, LocalDateTime updatedAt, @JsonIgnore long passwordVersion) {}
