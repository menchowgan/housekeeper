package com.housekeeper.services;

public class ResourceNotFoundException extends RuntimeException {
    static <T> T required(T value) {
        if (value == null) throw new ResourceNotFoundException();
        return value;
    }
}
