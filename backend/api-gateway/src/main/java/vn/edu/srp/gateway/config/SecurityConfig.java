package vn.edu.srp.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

/**
 * Xac thuc JWT tai bien (muc 9.1): Gateway verify chu ky mot lan cho ca he Java lan Python,
 * cac dich vu phia sau chi doc header X-User-Id / X-Roles.
 * Gateway chay tren WebFlux nen dung SecurityWebFilterChain, khong phai SecurityFilterChain.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    /**
     * Duong dan cong khai: chua co token thi khong the lay duoc token.
     * JWKS de client/dich vu khac lay khoa cong khai; actuator la cua chinh Gateway.
     */
    private static final String[] PUBLIC_PATHS = {
            "/api/identity/auth/register",
            "/api/identity/auth/login",
            "/api/identity/auth/refresh",
            "/api/identity/.well-known/**",
            "/actuator/**"
    };

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                // API thuan bearer token: khong cookie phien nen CSRF/basic/form deu thua.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                // Stateless: khong luu SecurityContext vao WebSession, moi request tu chung minh bang JWT.
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(ex -> ex
                        .pathMatchers(PUBLIC_PATHS).permitAll()
                        // Con lai (/api/**, /ws/**) bat buoc JWT hop le; thieu/hong token -> 401.
                        .anyExchange().authenticated())
                // Khoa cong khai lay qua JWKS, cau hinh o application.yml (nap luoi khi co request dau tien
                // -> Gateway van khoi dong duoc khi identity-service chua len).
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}
