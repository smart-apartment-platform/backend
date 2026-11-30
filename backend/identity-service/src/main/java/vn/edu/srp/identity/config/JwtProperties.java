package vn.edu.srp.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Cau hinh JWT (muc 9.1). Khoa PEM de trong o application.yml va duoc nap tu bien
 * moi truong khi trien khai — xem JwtConfig.
 */
@ConfigurationProperties(prefix = "srp.jwt")
public record JwtProperties(
        String issuer,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        String privateKey,
        String publicKey) {
}
