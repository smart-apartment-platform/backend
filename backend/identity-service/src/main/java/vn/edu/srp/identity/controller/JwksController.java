package vn.edu.srp.identity.controller;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Muc 9.1: api-gateway lay khoa cong khai o day de verify JWT tai bien. */
@RestController
public class JwksController {

    private final Map<String, Object> jwks;

    JwksController(RSAKey rsaKey) {
        // toPublicJWK() loc bo tham so bi mat -> khong bao gio lo `d`, `p`, `q`...
        this.jwks = new JWKSet(rsaKey.toPublicJWK()).toJSONObject();
    }

    @GetMapping("/.well-known/jwks.json")
    Map<String, Object> jwks() {
        return jwks;
    }
}
