package com.housekeeper.services;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ConfigCipher {
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public ConfigCipher(@Value("${HK_CONFIG_KEY:}") String hex) {
        key = hex.isEmpty() ? null : new SecretKeySpec(HexFormat.of().parseHex(hex), "AES");
    }

    private Cipher cipher(int mode, long id, String scope, byte[] nonce) throws GeneralSecurityException {
        if (key == null) throw new IllegalStateException("HK_CONFIG_KEY is required");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(ByteBuffer.allocate(8).putLong(id).array());
        if (scope != null) cipher.updateAAD(scope.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    String encrypt(long id, String scope, String value) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            byte[] data = cipher(Cipher.ENCRYPT_MODE, id, scope, nonce).doFinal(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(12 + data.length).put(nonce).put(data).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot protect key", e);
        }
    }

    String decrypt(long id, String scope, String encoded) {
        try {
            byte[] data = Base64.getDecoder().decode(encoded);
            byte[] plain = cipher(Cipher.DECRYPT_MODE, id, scope, Arrays.copyOf(data, 12)).doFinal(data, 12, data.length - 12);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot read key", e);
        }
    }
}
