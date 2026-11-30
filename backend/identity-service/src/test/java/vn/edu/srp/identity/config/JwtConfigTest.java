package vn.edu.srp.identity.config;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class JwtConfigTest {

    @Test
    void cungCapKhoaPemThiKidKhongDoiGiuaCacLanKhoiDong() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        JwtProperties props = new JwtProperties(
                "srp-identity", Duration.ofMinutes(15), Duration.ofDays(7),
                Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()),
                Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));

        RSAKey lan1 = new JwtConfig().rsaKey(props);
        RSAKey lan2 = new JwtConfig().rsaKey(props);

        assertThat(lan1.getKeyID()).isEqualTo(lan2.getKeyID());
    }
}
