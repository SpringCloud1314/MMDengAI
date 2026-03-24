package com.monquiet.autogpt.config;

import com.monquiet.autogpt.util.EncryptionUtil;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EncryptionKeyConfig {

    @Value("${app.encryption.secret-key:}")
    private String secretKey;

    @Value("${app.encryption.legacy-keys:}")
    private String legacyKeys;

    @PostConstruct
    public void init() {
        if (secretKey != null && !secretKey.trim().isEmpty()) {
            EncryptionUtil.setPrimaryKey(secretKey.trim());
        }
        String[] legacy = parseLegacyKeys(legacyKeys);
        EncryptionUtil.setLegacyKeys(legacy);
    }

    private String[] parseLegacyKeys(String value) {
        if (value == null || value.trim().isEmpty()) {
            return new String[0];
        }
        String[] parts = value.split(",");
        for (int i = 0; i < parts.length; i++) {
            parts[i] = parts[i].trim();
        }
        return parts;
    }
}
