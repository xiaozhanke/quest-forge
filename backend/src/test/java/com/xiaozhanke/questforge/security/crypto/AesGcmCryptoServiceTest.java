package com.xiaozhanke.questforge.security.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * {@link AesGcmCryptoService} 加解密与篡改校验测试
 *
 * @author xiaozhanke
 */
class AesGcmCryptoServiceTest {

    @Test
    void 支持普通文本派生256位密钥并正确加解密() {
        AesGcmCryptoService service = new AesGcmCryptoService("quest-forge-dev-secret-passphrase");
        String plaintext = "sk-deepseek-real-secret-123456";

        String cipher1 = service.encrypt(plaintext);
        String cipher2 = service.encrypt(plaintext);

        assertThat(cipher1).startsWith("ENC:v1:");
        assertThat(cipher2).startsWith("ENC:v1:");
        // 随机 IV 保证相同明文密文不同
        assertThat(cipher1).isNotEqualTo(cipher2);
        assertThat(service.decrypt(cipher1)).isEqualTo(plaintext);
        assertThat(service.decrypt(cipher2)).isEqualTo(plaintext);
    }

    @Test
    void 支持32字节Base64密钥直接加解密() {
        byte[] rawKey = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
        String base64Key = Base64.getEncoder().encodeToString(rawKey);
        AesGcmCryptoService service = new AesGcmCryptoService(base64Key);

        String cipher = service.encrypt("sk-base64-key-test");
        assertThat(service.decrypt(cipher)).isEqualTo("sk-base64-key-test");
    }

    @Test
    void 密文被篡改或密钥不匹配时拒绝解密() {
        AesGcmCryptoService service1 = new AesGcmCryptoService("secret-one");
        AesGcmCryptoService service2 = new AesGcmCryptoService("secret-two");

        String cipher = service1.encrypt("sk-sensitive-token");
        assertThatIllegalStateException().isThrownBy(() -> service2.decrypt(cipher));

        String tampered = cipher.substring(0, cipher.length() - 2) + "AA";
        assertThatIllegalStateException().isThrownBy(() -> service1.decrypt(tampered));
    }

    @Test
    void 空白主密钥初始化立即失败() {
        assertThatIllegalArgumentException().isThrownBy(() -> new AesGcmCryptoService("  "));
    }

}
