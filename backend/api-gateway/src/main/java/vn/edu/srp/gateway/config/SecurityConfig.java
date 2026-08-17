package vn.edu.srp.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;

import reactor.core.publisher.Mono;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import vn.edu.srp.gateway.ProblemResponse;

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
            "/api/v1/identity/auth/register",
            "/api/v1/identity/auth/login",
            "/api/v1/identity/auth/refresh",
            "/api/v1/identity/.well-known/**",
            // Trang tai lieu API: tien thu luc phat trien, KHONG duoc mo o moi truong that.
            // TODO truoc khi trien khai: bo hai dong duoi hoac chan bang RBAC.
            "/api/v1/identity/swagger-ui/**",
            "/api/v1/identity/v3/api-docs/**",
            "/api/v1/*/actuator/**",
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

                        // --- Phan quyen theo vai tro (muc 9.2) -------------------------------
                        // Ai dang nhap cung xem duoc ho so cua chinh minh va tu dang xuat.
                        // Hai dong nay phai dung TRUOC luat /identity/** ben duoi.
                        .pathMatchers("/api/v1/identity/auth/me",
                                      "/api/v1/identity/auth/logout").authenticated()

                        // Quan tri tai khoan va phan quyen: chi System Administrator.
                        // Dat truoc khi co endpoint that -> endpoint moi mac dinh DONG, khong ho.
                        .pathMatchers("/api/v1/identity/**").hasRole("ADMIN")

                        // Du lieu tai chinh: bao ve KHONG duoc xem. Day dung la dieu muc 8.2
                        // cam ket — nhan vien bao ve hoi doanh thu thi bi chan o tang RBAC,
                        // ke ca khi hoi thong qua AI Agent (agent dung token cua chinh ho).
                        .pathMatchers("/api/v1/billing/**").hasAnyRole("ADMIN", "MANAGER", "RESIDENT")

                        // Kiem soat ra vao, canh bao, dashboard van hanh: cu dan khong co
                        // nghiep vu nay trong bang chuc nang.
                        .pathMatchers("/api/v1/access/**").hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        .pathMatchers("/ws/**").hasAnyRole("ADMIN", "MANAGER", "SECURITY")

                        // residence/** va ai/**: ca bon vai tro deu co phan viec, khac nhau o
                        // PHAM VI BAN GHI chu khong o duong dan (cu dan chi thay du lieu cua
                        // chinh minh). Loc theo ban ghi phai lam trong dich vu, khong lam duoc
                        // o gateway vi gateway khong biet ban ghi thuoc ve ai.
                        .anyExchange().authenticated())
                // Khoa cong khai lay qua JWKS, cau hinh o application.yml (nap luoi khi co request dau tien
                // -> Gateway van khoi dong duoc khi identity-service chua len).
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesConverter())))
                // Mac dinh Spring Security tra 401 voi body RONG. Doi sang RFC 7807 cho dong
                // dang voi loi cua cac dich vu phia sau — client chi xu ly mot dinh dang loi.
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((exchange, ex) -> ProblemResponse.write(
                                exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                                "thieu hoac sai access token"))
                        .accessDeniedHandler((exchange, ex) -> ProblemResponse.write(
                                exchange.getResponse(), HttpStatus.FORBIDDEN,
                                "khong du quyen truy cap tai nguyen nay")))
                .build();
    }

    /**
     * Token cua he thong dung claim {@code roles: ["ADMIN"]}, trong khi Spring Security
     * mac dinh chi doc claim {@code scope}/{@code scp} va gan tien to {@code SCOPE_}.
     * Khong co bo chuyen doi nay thi {@code hasRole("ADMIN")} o tren KHONG BAO GIO khop
     * — moi request deu 403 du token ghi dung vai tro.
     *
     * <p>{@code hasRole("X")} doi authority ten {@code ROLE_X}, nen tien to phai la ROLE_.
     */
    private static Converter<Jwt, Mono<AbstractAuthenticationToken>> rolesConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
