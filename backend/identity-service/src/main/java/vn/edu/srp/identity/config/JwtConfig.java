package vn.edu.srp.identity.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Cap khoa RSA dung de ky JWT RS256 va cong bo qua JWKS (muc 9.1). */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);

    @Bean
    RSAKey rsaKey(JwtProperties props) throws GeneralSecurityException, JOSEException {
        KeyPair keyPair = hasConfiguredKeys(props) ? loadPem(props) : generateEphemeralKeyPair();
        // kid = thumbprint cua khoa cong khai: cung mot cap khoa thi kid khong doi qua cac lan
        // restart, nen token da phat hanh van duoc gateway chap nhan.
        return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey(keyPair.getPrivate())
                .keyIDFromThumbprint()
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey rsaKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    /** Chi dung khi dang xuat: doc `jti` va han con lai cua access token de blacklist. */
    @Bean
    JwtDecoder jwtDecoder(RSAKey rsaKey) throws JOSEException {
        return NimbusJwtDecoder.withPublicKey(rsaKey.toRSAPublicKey()).build();
    }

    private static boolean hasConfiguredKeys(JwtProperties props) {
        return props.privateKey() != null && !props.privateKey().isBlank()
                && props.publicKey() != null && !props.publicKey().isBlank();
    }

    private static KeyPair loadPem(JwtProperties props) throws GeneralSecurityException {
        KeyFactory factory = KeyFactory.getInstance("RSA");
        return new KeyPair(
                factory.generatePublic(new X509EncodedKeySpec(der(props.publicKey()))),
                factory.generatePrivate(new PKCS8EncodedKeySpec(der(props.privateKey()))));
    }

    /** Bo dong -----BEGIN/END----- roi giai Base64 phan than PEM. */
    private static byte[] der(String pem) {
        return Base64.getMimeDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", ""));
    }

    private static KeyPair generateEphemeralKeyPair() throws NoSuchAlgorithmException {
        log.warn("""
                srp.jwt.private-key/public-key chua duoc cau hinh -> tu sinh cap RSA 2048 luc khoi dong.
                Moi lan restart sinh khoa moi, nen TOAN BO token da phat hanh se mat hieu luc va
                api-gateway phai lay lai /.well-known/jwks.json.
                TODO: moi truong demo/prod bat buoc nap khoa PEM tu secret qua bien moi truong
                JWT_PRIVATE_KEY / JWT_PUBLIC_KEY (muc 6.6.7 — khong de khoa trong ma nguon).""");
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }
}
