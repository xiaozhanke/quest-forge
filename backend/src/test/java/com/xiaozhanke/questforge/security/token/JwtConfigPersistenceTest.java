package com.xiaozhanke.questforge.security.token;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link JwtConfig} RSA 密钥持久化与一致性测试
 *
 * @author xiaozhanke
 */
class JwtConfigPersistenceTest {

    @TempDir
    Path tempDir;

    @Test
    void 首次自动创建目录并持久化600权限PEM密钥且多次加载完全一致() throws Exception {
        Path keyFile = tempDir.resolve("nested/config/jwt-rsa.pem");

        KeyPair firstPair = JwtConfig.loadOrCreateRsaKeyPair(keyFile);
        assertThat(Files.exists(keyFile)).isTrue();
        assertThat(((RSAPublicKey) firstPair.getPublic()).getModulus().bitLength()).isEqualTo(2048);

        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(keyFile);
            assertThat(PosixFilePermissions.toString(permissions)).isEqualTo("rw-------");
        }

        // 再次加载同一个文件，验证公私钥和 kid 严格一致
        KeyPair secondPair = JwtConfig.loadOrCreateRsaKeyPair(keyFile);
        assertThat(secondPair.getPublic().getEncoded()).isEqualTo(firstPair.getPublic().getEncoded());
        assertThat(secondPair.getPrivate().getEncoded()).isEqualTo(firstPair.getPrivate().getEncoded());

        RSAKey firstRsaKey = JwtConfig.buildRsaKey(firstPair);
        RSAKey secondRsaKey = JwtConfig.buildRsaKey(secondPair);
        assertThat(secondRsaKey.getKeyID()).isEqualTo(firstRsaKey.getKeyID());

        // 使用第一次密钥签名，第二次加载的公钥可成功验签
        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(firstRsaKey.getKeyID()).build(),
                new JWTClaimsSet.Builder().subject("teacher").issueTime(new Date()).build()
        );
        JWSSigner signer = new RSASSASigner(firstRsaKey);
        signedJwt.sign(signer);

        JWSVerifier verifier = new RSASSAVerifier(secondRsaKey.toRSAPublicKey());
        assertThat(signedJwt.verify(verifier)).isTrue();
    }

}
