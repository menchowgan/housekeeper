package com.housekeeper.dto;

public final class PasswordPolicy {
    private PasswordPolicy() {}

    public static boolean accepts(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) return false;
        boolean upper = false, lower = false, digit = false, special = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c >= 'A' && c <= 'Z') upper = true;
            else if (c >= 'a' && c <= 'z') lower = true;
            else if (c >= '0' && c <= '9') digit = true;
            else special = true;
        }
        return upper && lower && digit && special;
    }
}
