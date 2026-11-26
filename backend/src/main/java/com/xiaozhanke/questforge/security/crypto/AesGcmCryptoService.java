package com.xiaozhanke.questforge.security.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 基于 AES-256-GCM 的敏感凭证加解密服务
 *
 * @author xiaozhanke
 */
@Service
public class AesGcmCryptoService {

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String CIPHER_PREFIX = "ENC:v1:";
    private static final int AES_KEY_BYTES = 32;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public AesGcmCryptoService(@Value("${app.security.crypto.secret}") String secret) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalArgumentException("加密主密钥 app.security.crypto.secret 不能为空");
        }
        this.secretKey = deriveAes256Key(secret.trim());
    }

    /**
     * 使用 AES-256-GCM 加密明文
     *
     * @param plaintext 明文
     * @return 带版本前缀的 Base64 密文
     */
    public String encrypt(String plaintext) {
        if (!StringUtils.hasText(plaintext)) {
            throw new IllegalArgumentException("待加密明文不能为空");
        }
        byte[] iv = new byte[GCM_IV_BYTES];
        secureRandom.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv)
                    .put(encrypted)
                    .array();
            return CIPHER_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("敏感数据加密失败", e);
        }
    }

    /**
     * 解密 AES-256-GCM 密文
     *
     * @param cipherText 带版本前缀的 Base64 密文
     * @return 明文
     */
    public String decrypt(String cipherText) {
        if (!StringUtils.hasText(cipherText) || !cipherText.startsWith(CIPHER_PREFIX)) {
            throw new IllegalArgumentException("密文格式非法，缺少版本前缀");
        }
        String payload = cipherText.substring(CIPHER_PREFIX.length());
        byte[] combined;
        try {
            combined = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("密文 Base64 解码失败", e);
        }
        if (combined.length <= GCM_IV_BYTES) {
            throw new IllegalArgumentException("密文长度非法");
        }
        byte[] iv = new byte[GCM_IV_BYTES];
        byte[] encrypted = new byte[combined.length - GCM_IV_BYTES];
        System.arraycopy(combined, 0, iv, 0, GCM_IV_BYTES);
        System.arraycopy(combined, GCM_IV_BYTES, encrypted, 0, encrypted.length);

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plainBytes = cipher.doFinal(encrypted);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("敏感数据解密失败或密文已被篡改", e);
        }
    }

    private SecretKey deriveAes256Key(String secret) {
        byte[] rawBytes = tryDecodeBase64Key(secret);
        if (rawBytes != null && rawBytes.length == AES_KEY_BYTES) {
            return new SecretKeySpec(rawBytes, ALGORITHM);
        }
        // 非 32 字节 Base64 文本统一经 SHA-256 派生为 256 位密钥
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(secret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(hashed, ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("无法初始化 SHA-256 密钥派生算法", e);
        }
    }

    private byte[] tryDecodeBase64Key(String secret) {
        try {
            return Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

}
