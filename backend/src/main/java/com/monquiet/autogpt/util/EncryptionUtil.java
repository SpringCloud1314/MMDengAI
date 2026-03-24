package com.monquiet.autogpt.util;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class EncryptionUtil {

    private static final String ALGORITHM = "AES";
    
    // 我们约定使用 16/24/32 字节长度的字符串作为 key，这里暂用写死的默认值或通过外部注入
    // 此秘钥在生产中应放到配置中，为简便我们写个默认的安全长度 key: "MMDengGPT_Key123" (16 bytes)
    private static final String DEFAULT_KEY = "MMDengGPT_Key123";
    private static volatile String primaryKey = DEFAULT_KEY;
    private static volatile String[] legacyKeys = new String[0];

    public static String encrypt(String plainText, String keyString) {
        if (plainText == null || plainText.trim().isEmpty()) return plainText;
        try {
            SecretKeySpec key = new SecretKeySpec(getKeyBytes(keyString), ALGORITHM);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encryptedBytes);
        } catch (Exception e) {
            throw new RuntimeException("加密失败", e);
        }
    }

    public static String decrypt(String encryptedText, String keyString) {
        if (encryptedText == null || encryptedText.trim().isEmpty()) return encryptedText;
        try {
            SecretKeySpec key = new SecretKeySpec(getKeyBytes(keyString), ALGORITHM);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key);
            byte[] decryptedBytes = cipher.doFinal(Base64.getDecoder().decode(encryptedText));
            return new String(decryptedBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("解密失败", e);
        }
    }
    
    public static String encrypt(String plainText) {
        return encrypt(plainText, primaryKey);
    }
    
    public static String decrypt(String encryptedText) {
        if (encryptedText == null || encryptedText.trim().isEmpty()) return encryptedText;
        RuntimeException last = null;
        String[] keys = buildKeyChain();
        for (String key : keys) {
            if (key == null || key.trim().isEmpty()) {
                continue;
            }
            try {
                return decrypt(encryptedText, key);
            } catch (RuntimeException ex) {
                last = ex;
            }
        }
        if (last != null) {
            throw last;
        }
        return decrypt(encryptedText, DEFAULT_KEY);
    }

    public static void setPrimaryKey(String key) {
        if (key != null && !key.trim().isEmpty()) {
            primaryKey = key.trim();
        }
    }

    public static void setLegacyKeys(String[] keys) {
        if (keys == null) {
            legacyKeys = new String[0];
            return;
        }
        legacyKeys = keys;
    }

    private static byte[] getKeyBytes(String keyString) {
        byte[] originalBytes = keyString.getBytes(StandardCharsets.UTF_8);
        int keySize = 16;
        if (originalBytes.length >= 32) {
            keySize = 32;
        } else if (originalBytes.length >= 24) {
            keySize = 24;
        }
        byte[] keyBytes = new byte[keySize];
        System.arraycopy(originalBytes, 0, keyBytes, 0, Math.min(originalBytes.length, keySize));
        return keyBytes;
    }

    private static String[] buildKeyChain() {
        int extra = includesDefaultKey() ? 0 : 1;
        String[] keys = new String[1 + legacyKeys.length + extra];
        keys[0] = primaryKey;
        if (legacyKeys.length > 0) {
            System.arraycopy(legacyKeys, 0, keys, 1, legacyKeys.length);
        }
        if (extra == 1) {
            keys[keys.length - 1] = DEFAULT_KEY;
        }
        return keys;
    }

    private static boolean includesDefaultKey() {
        if (DEFAULT_KEY.equals(primaryKey)) {
            return true;
        }
        for (String key : legacyKeys) {
            if (DEFAULT_KEY.equals(key)) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * 将字符串如 "https://apimail.xxx.com" 脱敏为 "https://api***xxx.com"
     */
    public static String maskMiddle(String str) {
        if (str == null || str.length() <= 6) return str;
        int len = str.length();
        int keep = len / 3;
        StringBuilder masked = new StringBuilder(str.substring(0, keep));
        masked.append("***");
        masked.append(str.substring(len - keep));
        return masked.toString();
    }
    
    public static String maskPassword(String pwd) {
        if (pwd == null || pwd.length() <= 3) return "***";
        return pwd.substring(0, 3) + "*********";
    }
}
