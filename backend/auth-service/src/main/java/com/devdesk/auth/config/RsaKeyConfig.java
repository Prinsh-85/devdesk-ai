package com.devdesk.auth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;

/**
 * Configures BCrypt password hashing and RS256 RSA keypair beans for JWT signing and JWKS exposure.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties({AuthJwtProperties.class, AuthBootstrapProperties.class, AuthKafkaProperties.class})
public class RsaKeyConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public RSAKey rsaSigningKey(AuthJwtProperties properties) {
        boolean configuredPrivateKey = StringUtils.hasText(properties.getPrivateKeyPem());
        KeyPair keyPair = resolveKeyPair(properties);
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();

        // Use a unique kid for ephemeral dev keys so Gateway/microservices auto-refresh JWKS on auth-service restart.
        String effectiveKeyId = configuredPrivateKey
                ? properties.getKeyId()
                : properties.getKeyId() + "-" + UUID.randomUUID().toString().substring(0, 8);
        properties.setKeyId(effectiveKeyId);

        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(effectiveKeyId)
                .build();
    }

    @Bean
    public JWKSet publicJwkSet(RSAKey rsaSigningKey) {
        return new JWKSet(rsaSigningKey.toPublicJWK());
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey rsaSigningKey) {
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaSigningKey));
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    public JwtDecoder jwtDecoder(RSAKey rsaSigningKey) {
        try {
            return NimbusJwtDecoder.withPublicKey(rsaSigningKey.toRSAPublicKey()).build();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize RS256 JwtDecoder", ex);
        }
    }

    private KeyPair resolveKeyPair(AuthJwtProperties properties) {
        if (StringUtils.hasText(properties.getPrivateKeyPem())) {
            RSAPrivateKey privateKey = parsePrivateKey(properties.getPrivateKeyPem());
            RSAPublicKey publicKey = StringUtils.hasText(properties.getPublicKeyPem())
                    ? parsePublicKey(properties.getPublicKeyPem())
                    : derivePublicKey(privateKey);
            log.info("Loaded configured RS256 RSA keypair (keyId='{}')", properties.getKeyId());
            return new KeyPair(publicKey, privateKey);
        }

        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            log.warn("Generated ephemeral RSA-2048 keypair for local development; "
                    + "set AUTH_JWT_PRIVATE_KEY for persistent multi-instance tokens.");
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate RSA-2048 keypair", ex);
        }
    }

    private RSAPrivateKey parsePrivateKey(String pem) {
        try {
            String normalized = normalizePem(pem, "PRIVATE KEY");
            byte[] decoded = Base64.getDecoder().decode(normalized);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) keyFactory.generatePrivate(new PKCS8EncodedKeySpec(decoded));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid AUTH_JWT_PRIVATE_KEY PKCS#8 PEM format", ex);
        }
    }

    private RSAPublicKey parsePublicKey(String pem) {
        try {
            String normalized = normalizePem(pem, "PUBLIC KEY");
            byte[] decoded = Base64.getDecoder().decode(normalized);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) keyFactory.generatePublic(new X509EncodedKeySpec(decoded));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid AUTH_JWT_PUBLIC_KEY X.509 PEM format", ex);
        }
    }

    private RSAPublicKey derivePublicKey(RSAPrivateKey privateKey) {
        if (!(privateKey instanceof RSAPrivateCrtKey crtKey)) {
            throw new IllegalArgumentException(
                    "AUTH_JWT_PUBLIC_KEY is required when private key is not RSAPrivateCrtKey");
        }
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            RSAPublicKeySpec spec = new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent());
            return (RSAPublicKey) keyFactory.generatePublic(spec);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to derive RSA public key from private key", ex);
        }
    }

    private String normalizePem(String rawPem, String label) {
        return rawPem.replace("\\n", "\n")
                .replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "")
                .replaceAll("\\s+", "");
    }
}
