package com.xiaozhanke.questforge.security.token;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.xiaozhanke.questforge.security.user.SecurityUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * JWT 配置类，支持 RSA 密钥对文件持久化
 *
 * @author xiaozhanke
 */
@Slf4j
@Configuration
public class JwtConfig {

    private static final String PRIVATE_KEY_BEGIN = "-----BEGIN PRIVATE KEY-----";
    private static final String PRIVATE_KEY_END = "-----END PRIVATE KEY-----";
    private static final String PUBLIC_KEY_BEGIN = "-----BEGIN PUBLIC KEY-----";
    private static final String PUBLIC_KEY_END = "-----END PUBLIC KEY-----";

    private static final Pattern PRIVATE_KEY_PATTERN = Pattern.compile(
            "-----BEGIN PRIVATE KEY-----(.*?)-----END PRIVATE KEY-----", Pattern.DOTALL);
    private static final Pattern PUBLIC_KEY_PATTERN = Pattern.compile(
            "-----BEGIN PUBLIC KEY-----(.*?)-----END PUBLIC KEY-----", Pattern.DOTALL);

    private static final Set<PosixFilePermission> OWNER_ONLY_RW =
            PosixFilePermissions.fromString("rw-------");

    private static final int RSA_KEY_SIZE = 2048;

    @Value("${app.security.jwt.key-location:./config/jwt-rsa.pem}")
    private String keyLocation;

    /**
     * 生成 2048 位 RSA 密钥对
     *
     * @return 生成的密钥对
     */
    public static KeyPair generateRsaKey() {
        try {
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
            keyPairGenerator.initialize(RSA_KEY_SIZE);
            return keyPairGenerator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("RSA 密钥生成失败", e);
        }
    }

    /**
     * 从指定 PEM 文件加载 RSA 密钥对；若文件不存在则生成并落盘（权限 600）
     *
     * @param keyPath PEM 密钥文件路径
     * @return RSA 密钥对
     */
    public static synchronized KeyPair loadOrCreateRsaKeyPair(Path keyPath) {
        if (keyPath == null) {
            throw new IllegalArgumentException("RSA 密钥文件路径不能为空");
        }
        Path normalizedPath = keyPath.toAbsolutePath().normalize();
        if (Files.exists(normalizedPath)) {
            log.info("从持久化文件加载 JWT RSA 密钥对: [path={}]", normalizedPath);
            return readPemKeyPair(normalizedPath);
        }
        log.info("JWT RSA 密钥文件不存在，正在生成并落盘: [path={}]", normalizedPath);
        KeyPair keyPair = generateRsaKey();
        writePemKeyPair(normalizedPath, keyPair);
        return keyPair;
    }

    /**
     * 基于 RSA 密钥对构建带确定性 keyID 的 JWK RSAKey，保证重启后 kid 一致
     *
     * @param keyPair RSA 密钥对
     * @return Nimbus RSAKey
     */
    public static RSAKey buildRsaKey(KeyPair keyPair) {
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(computeKeyId(publicKey))
                .build();
    }

    private static KeyPair readPemKeyPair(Path keyPath) {
        try {
            String pem = Files.readString(keyPath, StandardCharsets.UTF_8);
            byte[] privateBytes = extractPemBlock(pem, PRIVATE_KEY_PATTERN, "PRIVATE KEY");
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            PrivateKey privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));

            PublicKey publicKey;
            Matcher publicMatcher = PUBLIC_KEY_PATTERN.matcher(pem);
            if (publicMatcher.find()) {
                byte[] publicBytes = Base64.getMimeDecoder().decode(publicMatcher.group(1));
                publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(publicBytes));
            } else if (privateKey instanceof RSAPrivateCrtKey crtKey) {
                // 若外部仅挂载了 PKCS#8 私钥，则由 CRT 参数推导公钥
                BigInteger modulus = crtKey.getModulus();
                BigInteger exponent = crtKey.getPublicExponent();
                publicKey = keyFactory.generatePublic(new RSAPublicKeySpec(modulus, exponent));
            } else {
                throw new IllegalStateException("PEM 文件缺少 PUBLIC KEY 且无法从私钥推导公钥");
            }
            return new KeyPair(publicKey, privateKey);
        } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("读取 JWT RSA 密钥文件失败: " + keyPath, e);
        }
    }

    private static void writePemKeyPair(Path keyPath, KeyPair keyPair) {
        try {
            Path parent = keyPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String pemContent = encodePem("PRIVATE KEY", PRIVATE_KEY_BEGIN, PRIVATE_KEY_END,
                    keyPair.getPrivate().getEncoded())
                    + encodePem("PUBLIC KEY", PUBLIC_KEY_BEGIN, PUBLIC_KEY_END,
                    keyPair.getPublic().getEncoded());

            // 创建文件时优先赋予仅属主可读写的 600 权限，避免文件暴露窗口
            if (supportsPosixPermissions()) {
                if (!Files.exists(keyPath)) {
                    Files.createFile(keyPath, PosixFilePermissions.asFileAttribute(OWNER_ONLY_RW));
                }
                Files.setPosixFilePermissions(keyPath, OWNER_ONLY_RW);
            }
            Files.writeString(keyPath, pemContent, StandardCharsets.UTF_8);
            if (!supportsPosixPermissions()) {
                applyFallbackPermissions(keyPath);
            }
        } catch (IOException e) {
            throw new IllegalStateException("写入 JWT RSA 密钥文件失败: " + keyPath, e);
        }
    }

    private static boolean supportsPosixPermissions() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }

    private static void applyFallbackPermissions(Path keyPath) {
        java.io.File file = keyPath.toFile();
        boolean readCleared = file.setReadable(false, false);
        boolean readOwner = file.setReadable(true, true);
        boolean writeCleared = file.setWritable(false, false);
        boolean writeOwner = file.setWritable(true, true);
        if (!readCleared || !readOwner || !writeCleared || !writeOwner) {
            log.warn("非 POSIX 文件系统下收窄密钥文件权限未能全部生效: [path={}]", keyPath);
        }
    }

    private static byte[] extractPemBlock(String pem, Pattern pattern, String blockName) {
        Matcher matcher = pattern.matcher(pem);
        if (!matcher.find()) {
            throw new IllegalStateException("PEM 文件缺少块: " + blockName);
        }
        return Base64.getMimeDecoder().decode(matcher.group(1));
    }

    private static String encodePem(String ignoredLabel, String beginMarker, String endMarker, byte[] derBytes) {
        String encoded = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(derBytes);
        return beginMarker + "\n" + encoded + "\n" + endMarker + "\n";
    }

    private static String computeKeyId(RSAPublicKey publicKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(publicKey.getEncoded());
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("计算 RSA 公钥指纹失败", e);
        }
    }

    /**
     * 生成 JWKSource，提供持久化 RSA 密钥用于 JWT 令牌的签名和验证
     *
     * @return JWKSource 实例
     */
    @Bean
    public JWKSource<SecurityContext> jwkSource() {
        String configuredPath = StringUtils.hasText(keyLocation) ? keyLocation : "./config/jwt-rsa.pem";
        KeyPair keyPair = loadOrCreateRsaKeyPair(Paths.get(configuredPath));
        RSAKey rsaKey = buildRsaKey(keyPair);
        JWKSet jwkSet = new JWKSet(rsaKey);
        return new ImmutableJWKSet<>(jwkSet);
    }

    /**
     * 配置 JWT 解码器，基于 JWKSource 实现
     *
     * @param jwkSource JWKSource 实例
     * @return JwtDecoder 组件
     */
    @Bean
    public JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwkSource);
    }

    /**
     * 配置 OAuth2 令牌自定义逻辑
     * 该方法用于在 JWT 令牌中加入额外的 claims
     *
     * @return OAuth2TokenCustomizer 组件
     */
    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> jwtTokenCustomizer() {
        return context -> {
            Authentication principal = context.getPrincipal();
            if (principal.getPrincipal() instanceof SecurityUser securityUser) {
                // ID Token 处理，将 OIDC 用户信息存入 claims
                if (OidcParameterNames.ID_TOKEN.equals(context.getTokenType().getValue())) {
                    OidcUserInfo oidcUserInfo = OidcUserInfo.builder()
                            .subject(securityUser.getUsername())
                            .nickname(securityUser.getNickname())
                            .email(securityUser.getEmail())
                            .emailVerified(true)
                            .phoneNumber(securityUser.getPhone())
                            .phoneNumberVerified(true)
                            .build();
                    context.getClaims().claims(claims -> claims.putAll(oidcUserInfo.getClaims()));
                }
                // Access Token 处理，存入用户角色信息
                if (OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
                    context.getClaims().claims(claims -> {
                        Set<String> roles = AuthorityUtils.authorityListToSet(securityUser.getAuthorities())
                                .stream()
                                .map(c -> c.replaceFirst("^ROLE_", ""))
                                .collect(Collectors.collectingAndThen(Collectors.toSet(),
                                        Collections::unmodifiableSet));
                        claims.put("roles", roles);
                    });
                }
            }
        };
    }

}
