package vn.edu.srp.gateway.config;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoderInitializationException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;

import reactor.core.publisher.Mono;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.server.WebExceptionHandler;
import vn.edu.srp.gateway.dto.ProblemResponse;
import vn.edu.srp.gateway.service.AuditWriter;
import vn.edu.srp.gateway.controller.AuditController;
import vn.edu.srp.gateway.filter.JwtClaimsRelayFilter;

/**
 * Xac thuc JWT tai bien (muc 9.1): Gateway verify chu ky mot lan cho ca he Java lan Python,
 * cac dich vu phia sau chi doc header X-User-Id / X-Roles.
 * Gateway chay tren WebFlux nen dung SecurityWebFilterChain, khong phai SecurityFilterChain.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    /**
     * Decoder JWKS co the nem loi ha tang truoc khi OAuth2 tao duoc AuthenticationException.
     * Neu de mac dinh WebFlux se tra 500 kem body noi bo; client se tu dang xuat thay vi retry.
     */
    @Bean
    @Order(-3)
    WebExceptionHandler authenticationInfrastructureExceptionHandler() {
        return (exchange, error) -> loiHaTangXacThuc(error)
                ? ProblemResponse.write(exchange.getResponse(), HttpStatus.SERVICE_UNAVAILABLE,
                        "dich vu xac thuc tam thoi khong kha dung")
                : Mono.error(error);
    }

    /**
     * Duong dan cong khai: chua co token thi khong the lay duoc token.
     * JWKS de client/dich vu khac lay khoa cong khai; actuator la cua chinh Gateway.
     */
    private static final String[] PUBLIC_PATHS = {
            "/api/v1/identity/auth/register",
            "/api/v1/identity/auth/login",
            "/api/v1/identity/auth/refresh",
            // #1 goi P1: quen / dat lai mat khau — chua dang nhap duoc thi moi can.
            "/api/v1/identity/auth/forgot-password",
            "/api/v1/identity/auth/reset-password",
            "/api/v1/identity/.well-known/**",
            "/api/v1/billing/payments/momo/ipn",
            // CHI /health duoc mo (README + ONBOARDING dung lam smoke test, khong can token).
            // Cac endpoint actuator con lai doi ADMIN — xem luat trong authorizeExchange.
            "/api/v1/*/actuator/health",
            "/actuator/health"
    };

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, AuditWriter audit) {
        return http
                // API thuan bearer token: khong cookie phien nen CSRF/basic/form deu thua.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                // Stateless: khong luu SecurityContext vao WebSession, moi request tu chung minh bang JWT.
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(ex -> ex
                        .pathMatchers(PUBLIC_PATHS).permitAll()
                        // Tai lieu API (chi doc): Swagger UI cua gateway va OpenAPI JSON cua 5 dich
                        // vu. Chi dung duong /v3/api-docs, khong ** — moi duong khac van theo luat
                        // phan quyen ben duoi. Phai dung TRUOC luat /api/v1/<dich vu>/**.
                        .pathMatchers(HttpMethod.GET, ApiDocsConfig.PUBLIC_DOCS_PATHS).permitAll()

                        // Actuator ngoai /health (env, configprops, beans...) lo cau hinh he
                        // thong nen chi ADMIN. Dong nay phai dung TRUOC cac luat
                        // /api/v1/<dich vu>/** ben duoi, neu khong RESIDENT se doc duoc
                        // /api/v1/billing/actuator/** theo luat cua billing.
                        .pathMatchers("/actuator/**", "/api/v1/*/actuator/**").hasRole("ADMIN")

                        // --- Phan quyen theo vai tro (muc 9.2) -------------------------------
                        // Ai dang nhap cung xem duoc ho so cua chinh minh va tu dang xuat.
                        // Hai dong nay phai dung TRUOC luat /identity/** ben duoi.
                        .pathMatchers("/api/v1/identity/auth/me",
                                      "/api/v1/identity/auth/logout").authenticated()

                        // Quan tri tai khoan va phan quyen: chi System Administrator.
                        // Dat truoc khi co endpoint that -> endpoint moi mac dinh DONG, khong ho.
                        // P0-1b: danh sach nhan vien (MANAGER/SECURITY) de ban quan ly phan cong.
                        // Chi GET, chi dung duong nay — phai dat TRUOC luat /identity/** ben duoi.
                        // Quyen chi tiet REQUEST_MANAGE (phan cong yeu cau) va PATROL_CONFIG (phan cong tuan tra)
                        // cung can danh sach nay.
                        .pathMatchers(HttpMethod.GET, "/api/v1/identity/staff")
                                .hasAnyAuthority("ROLE_ADMIN", "ROLE_MANAGER", "PERM_REQUEST_MANAGE", "PERM_PATROL_CONFIG")
                        // residence goi thang identity-service:8081 de tao tai khoan cu dan; ke ca ADMIN
                        // cung khong duoc goi qua gateway (bo qua kiem tra ho so ben residence).
                        .pathMatchers("/api/v1/identity/internal/**").denyAll()
                        .pathMatchers("/api/v1/identity/**").hasRole("ADMIN")
                        // Nhat ky thao tac (#6 goi P1): AuditController ngay trong gateway, chi ADMIN.
                        .pathMatchers("/api/v1/audit", "/api/v1/audit/**").hasRole("ADMIN")
                        // AI Agent: trang quan tri (kho tri thuc, lich su moi nguoi) chi ADMIN; phan
                        // con lai cua /agent/** chi can dang nhap (roi vao anyExchange().authenticated()).
                        .pathMatchers("/api/v1/agent/admin", "/api/v1/agent/admin/**").hasRole("ADMIN")

                        // Du lieu tai chinh: bao ve KHONG duoc xem. Day dung la dieu muc 8.2
                        // cam ket — nhan vien bao ve hoi doanh thu thi bi chan o tang RBAC,
                        // ke ca khi hoi thong qua AI Agent (agent dung token cua chinh ho).
                        .pathMatchers("/api/v1/billing/**").hasAnyRole("ADMIN", "MANAGER", "RESIDENT")

                        // Kiem soat ra vao, canh bao, dashboard van hanh: cu dan khong co
                        // nghiep vu nay trong bang chuc nang.
                        // Endpoint noi bo ai-service <-> access-service (tra URL RTSP day du, co
                        // mat khau camera): ai-service goi thang access-service:8083, khong qua
                        // gateway. Phai dat TRUOC luat /access/** ben duoi.
                        .pathMatchers("/api/v1/access/internal/**").denyAll()
                        // Ngoai le: so lieu ra/vao hom nay cho bang dieu khien cua ban quan ly.
                        // Chi DOC, chi dung duong nay — phai dat TRUOC luat /access/** ben duoi.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/today")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        // Quan tri tuan tra (spec 2026-10-20): ADMIN cau hinh, MANAGER chi xem.
                        // Bao ve KHONG vao duoc — bao ve dung /security/patrol/me/** (sprint 2).
                        // Phai dat TRUOC luat /access/** ben duoi.
                        // Quyen chi tiet PATROL_CONFIG (MANAGER/SECURITY) duoc ghi nhu ADMIN.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/patrol/admin/**")
                                .hasAnyAuthority("ROLE_ADMIN", "ROLE_MANAGER", "PERM_PATROL_CONFIG")
                        .pathMatchers("/api/v1/access/security/patrol/admin/**")
                                .hasAnyAuthority("ROLE_ADMIN", "PERM_PATROL_CONFIG")
                        // Bao cao tuan tra: chi DOC; bao ve bi loc ve phan cong cua minh o service.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/patrol/reports/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        // P0-1: ban quan ly XEM lich su ra vao, su co, canh bao AI. Chi GET;
                        // moi phuong thuc ghi van chi SECURITY. Phai dat TRUOC luat /access/** ben duoi.
                        .pathMatchers(HttpMethod.GET,
                                      "/api/v1/access/security/access-events",
                                      "/api/v1/access/security/access-events/**",
                                      "/api/v1/access/security/incidents",
                                      "/api/v1/access/security/incidents/**",
                                      "/api/v1/access/security/alerts",
                                      "/api/v1/access/security/alerts/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        // --- Quyen chi tiet (PermissionCatalog): moi luat giu nguyen ai dang duoc
                        // phep hom nay (SECURITY, qua luat /access/** ben duoi) + PERM_<ma>.
                        // Phai dat SAU luat GET chi doc o tren (MANAGER van chi doc khi khong co
                        // perm) va TRUOC luat /access/** ben duoi.
                        .pathMatchers("/api/v1/access/security/alerts",
                                      "/api/v1/access/security/alerts/**",
                                      "/api/v1/access/security/incidents",
                                      "/api/v1/access/security/incidents/**")
                                .hasAnyAuthority("ROLE_SECURITY", "PERM_INCIDENT_HANDLE")
                        // CAMERA_MANAGE chi DOC cua (chon cua trong gan khi tao/sua cong); mo cua la DOOR_CONTROL.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/doors",
                                      "/api/v1/access/security/doors/**")
                                .hasAnyAuthority("ROLE_SECURITY", "PERM_DOOR_CONTROL", "PERM_CAMERA_MANAGE")
                        .pathMatchers("/api/v1/access/security/doors", "/api/v1/access/security/doors/**")
                                .hasAnyAuthority("ROLE_SECURITY", "PERM_DOOR_CONTROL")
                        // DOOR_CONTROL chi DOC cong (chon cong de mo); sua cong la CAMERA_MANAGE.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/gates",
                                      "/api/v1/access/security/gates/**")
                                .hasAnyAuthority("ROLE_SECURITY", "PERM_DOOR_CONTROL", "PERM_CAMERA_MANAGE")
                        .pathMatchers("/api/v1/access/security/gates", "/api/v1/access/security/gates/**",
                                      "/api/v1/access/security/cameras", "/api/v1/access/security/cameras/**")
                                .hasAnyAuthority("ROLE_SECURITY", "PERM_CAMERA_MANAGE")
                        .pathMatchers("/api/v1/access/**").hasRole("SECURITY")
                        .pathMatchers("/ws/**").hasAnyRole("ADMIN", "MANAGER", "SECURITY")

                        // --- residence/**: cu dan/can ho/ho gia dinh/phuong tien -------------
                        // Tach theo PHUONG THUC, khong tach theo duong dan: ca ba vai tro duoi
                        // day deu dung chung mot tap tai nguyen, khac nhau o PHAM VI BAN GHI.
                        //
                        // BAO VE khong co phan viec o day. Nghiep vu cong doc du lieu cu dan/xe
                        // tu ban sao cuc bo cua access-service (muc 5.2, dong bo qua Kafka), chu
                        // KHONG goi thang residence — nen SECURITY bi loai khoi ca hai dong.
                        //
                        // CU DAN chi duoc DOC. Tao/sua/xoa ban ghi cu dan, can ho, ho gia dinh
                        // la viec cua ban quan ly; truoc day ca hai deu lot vi anyExchange()
                        // chi doi "da dang nhap".
                        //
                        // NGOAI LE: /residents/me/** cho phep RESIDENT ghi de xac thuc CCCD.
                        // Phai dat TRUOC luat /residence/** tong quat de Spring Security uu tien dung.
                        .pathMatchers("/api/v1/residence/residents/me",
                                      "/api/v1/residence/residents/me/**")
                                .hasAnyRole("ADMIN", "MANAGER", "RESIDENT")
                        // Khach tham (spec 2026-10-02 muc 5.3): cu dan tu dang ky va xac nhan
                        // khach, bao ve tao khach vang lai va ghi de. Loc theo ban ghi (ai duoc
                        // duyet/huy luot nao) nam trong VisitorService — gateway khong biet ban
                        // ghi thuoc ve ai. Phai dat TRUOC luat /residence/** tong quat.
                        .pathMatchers("/api/v1/residence/visitors", "/api/v1/residence/visitors/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
                        // Don hang ship (spec 2026-10-04 muc 4): bao ve ghi nhan/giao, cu dan xem
                        // va xac nhan lay don CUA MINH, quan ly xem. Loc theo ban ghi nam trong
                        // ParcelService. Phai dat TRUOC luat /residence/** tong quat.
                        // PERM_PARCEL_HANDLE khong mo them ai o gateway (MANAGER da qua); no chi lam
                        // JwtClaimsRelayFilter them SECURITY vao X-Roles cho ParcelService.
                        .pathMatchers("/api/v1/residence/parcels", "/api/v1/residence/parcels/**")
                                .hasAnyAuthority("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_SECURITY", "ROLE_RESIDENT",
                                                 "PERM_PARCEL_HANDLE")
                        // Khan cap (spec 2026-10-05 muc 5): bao ve + quan ly DOC bang ca dang mo/lich su,
                        // chi BAO VE tiep nhan va dong ca. Cu dan bao/huy qua /residence/resident/emergencies
                        // (luat /residence/resident/** ben duoi). Phai dat TRUOC luat GET /residence/**
                        // tong quat — luat do cho RESIDENT doc va khong co SECURITY.
                        .pathMatchers(HttpMethod.GET, "/api/v1/residence/emergencies",
                                      "/api/v1/residence/emergencies/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        .pathMatchers("/api/v1/residence/emergencies",
                                      "/api/v1/residence/emergencies/**")
                                .hasRole("SECURITY")
                        // Upload/xem tep qua FileController cua residence: anh tuan tra cua bao ve (spec 2026-10-20)
                        // va anh/video dinh kem phan anh cua cu dan (RESIDENT). CHI hai duong nay —
                        // phan con lai cua residence van dong voi SECURITY. Ten file la UUID
                        // ngau nhien nen khong do duoc anh khac. Phai dat TRUOC luat /residence/** tong quat.
                        .pathMatchers(HttpMethod.POST, "/api/v1/residence/files/upload")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
                        .pathMatchers(HttpMethod.GET, "/api/v1/residence/files/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
                        // Không để client giả mạo lời gọi nội bộ giữa residence và access.
                        .pathMatchers("/api/v1/residence/resident/internal/**").denyAll()
                        // Viec duoc giao: nhan vien (ke ca bao ve chua co REQUEST_MANAGE) chi thay/xu ly
                        // yeu cau co assigneeId = minh — residence loc theo X-User-Id.
                        .pathMatchers("/api/v1/residence/resident/staff/requests",
                                      "/api/v1/residence/resident/staff/requests/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        // Quyen chi tiet cho bao ve: xu ly yeu cau / gui thong bao. Phai dat TRUOC
                        // luat /resident/admin/** ngay duoi.
                        .pathMatchers("/api/v1/residence/resident/admin/requests",
                                      "/api/v1/residence/resident/admin/requests/**")
                                .hasAnyAuthority("ROLE_ADMIN", "ROLE_MANAGER", "PERM_REQUEST_MANAGE")
                        .pathMatchers("/api/v1/residence/resident/admin/notifications",
                                      "/api/v1/residence/resident/admin/notifications/**")
                                .hasAnyAuthority("ROLE_ADMIN", "ROLE_MANAGER", "PERM_NOTIFICATION_SEND")
                        .pathMatchers("/api/v1/residence/resident/admin/**")
                                .hasAnyRole("ADMIN", "MANAGER")
                        .pathMatchers("/api/v1/residence/resident",
                                      "/api/v1/residence/resident/**")
                                .hasAnyRole("ADMIN", "MANAGER", "RESIDENT")
                        .pathMatchers(HttpMethod.GET, "/api/v1/residence/**")
                                .hasAnyRole("ADMIN", "MANAGER", "RESIDENT")
                        .pathMatchers("/api/v1/residence/**").hasAnyRole("ADMIN", "MANAGER")

                        // LOC THEO BAN GHI VAN CHUA CO. Gateway khong biet ban ghi thuoc ve ai,
                        // nen "cu dan chi thay du lieu cua chinh minh" bat buoc phai lam trong
                        // residence-service. Hai dong tren moi chan duoc theo duong dan.

                        // ai/**: CHAN TOAN BO. ai-service chi duoc goi NOI BO giua cac service
                        // (residence goi thang http://ai-service:8000, khong qua gateway), va
                        // endpoint /face/** nhan resident_id tuy y: mo ra ngoai la ai tu dang ky
                        // (/identity/auth/register cong khai, cap RESIDENT) cung dang ky duoc
                        // khuon mat vao ho so nguoi khac.
                        //
                        // Phai chan CA TIEN TO, khong chi /api/v1/ai/face/**: route ai-service co
                        // StripPrefix=3, nen /api/v1/ai/face/enroll thanh /face/enroll (404), con
                        // duong NHAN DOI /api/v1/ai/api/v1/ai/face/enroll bi cat thanh
                        // /api/v1/ai/face/enroll — toi dung endpoint that ma lot qua luat /face/**.
                        //
                        // Khi lam AI Agent (muc 8.2) can mo duong rieng thi them luat hep TRUOC dong nay.
                        .pathMatchers("/api/v1/ai/**").denyAll()
                        .anyExchange().authenticated())
                // Khoa cong khai lay qua JWKS, cau hinh o application.yml (nap luoi khi co request dau tien
                // -> Gateway van khoi dong duoc khi identity-service chua len).
                .oauth2ResourceServer(oauth2 -> oauth2
                        // BAT BUOC dat rieng o day. exceptionHandling ben duoi chi bat truong
                        // hop THIEU token; con token SAI (het han, sai chu ky) di theo duong
                        // khac va roi vao BearerTokenServerAuthenticationEntryPoint mac dinh —
                        // no tra 401 voi body RONG. Ket qua la cung mot ma 401 nhung hai dang
                        // phan hoi khac nhau, client khong biet duong nao ma lan.
                        .authenticationEntryPoint((exchange, ex) -> ProblemResponse.write(
                                exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                                "thieu hoac sai access token"))
                        // Khong danh dong identity/JWKS tam thoi khong truy cap duoc voi token
                        // sai: client can biet day la 503 de thu lai, khong dang xuat oan.
                        .authenticationFailureHandler((exchange, ex) -> {
                            if (loiHaTangXacThuc(ex)) {
                                return ProblemResponse.write(exchange.getExchange().getResponse(),
                                        HttpStatus.SERVICE_UNAVAILABLE,
                                        "dich vu xac thuc tam thoi khong kha dung");
                            }
                            return ProblemResponse.write(exchange.getExchange().getResponse(),
                                    HttpStatus.UNAUTHORIZED, "thieu hoac sai access token");
                        })
                        .bearerTokenConverter(bearerTokenConverter())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(rolesConverter())))
                // Mac dinh Spring Security tra 401 voi body RONG. Doi sang RFC 7807 cho dong
                // dang voi loi cua cac dich vu phia sau — client chi xu ly mot dinh dang loi.
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((exchange, ex) -> ProblemResponse.write(
                                exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                                "thieu hoac sai access token"))
                        // Bi chan quyen la su kien an ninh: ghi nhat ky thao tac (#6) roi moi tra 403.
                        .accessDeniedHandler((exchange, ex) -> audit.ghiBiChan(exchange, 403)
                                .then(ProblemResponse.write(exchange.getResponse(), HttpStatus.FORBIDDEN,
                                        "khong du quyen truy cap tai nguyen nay"))))
                .build();
    }

    private static boolean loiHaTangXacThuc(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof JwtDecoderInitializationException
                    || (current instanceof JwtException && !(current instanceof BadJwtException))) {
                return true;
            }
        }
        return false;
    }

    /**
     * WebSocket cua trinh duyet KHONG dat duoc header Authorization — API {@code WebSocket}
     * chi cho phep dat URL va subprotocol. Vi the {@code /ws/**} nhan token qua query
     * {@code ?access_token=...}; moi duong dan khac van BAT BUOC dung header nhu cu.
     *
     * <p>Danh doi: token nam trong URL nen se roi vao access log cua nginx va gateway
     * (RFC 6750 muc 2.3 khuyen khong dung). Chi mo cho dung {@code /ws/**} de thu hep
     * pham vi; truoc khi trien khai that can che tham so nay trong log.
     */
    private static ServerAuthenticationConverter bearerTokenConverter() {
        ServerBearerTokenAuthenticationConverter fromHeader = new ServerBearerTokenAuthenticationConverter();

        ServerBearerTokenAuthenticationConverter fromQuery = new ServerBearerTokenAuthenticationConverter();
        fromQuery.setAllowUriQueryParameter(true);

        return exchange -> exchange.getRequest().getPath().value().startsWith("/ws/")
                ? fromQuery.convert(exchange)
                : fromHeader.convert(exchange);
    }

    /**
     * Token cua he thong dung claim {@code roles: ["ADMIN"]}, trong khi Spring Security
     * mac dinh chi doc claim {@code scope}/{@code scp} va gan tien to {@code SCOPE_}.
     * Khong co bo chuyen doi nay thi {@code hasRole("ADMIN")} o tren KHONG BAO GIO khop
     * — moi request deu 403 du token ghi dung vai tro.
     *
     * <p>{@code hasRole("X")} doi authority ten {@code ROLE_X}, nen tien to phai la ROLE_.
     * ADMIN duoc mo rong them MANAGER va SECURITY (xem {@link VaiTro}).
     *
     * <p>Them {@code PERM_<ma>} cho moi quyen chi tiet con hieu luc (claim {@code perms}, loc qua
     * {@link PermissionCatalog#hieuLuc}: ma la hoac khong cap duoc cho vai tro thi bo).
     */
    private static Converter<Jwt, Mono<AbstractAuthenticationToken>> rolesConverter() {
        // ADMIN mo rong thanh ADMIN + MANAGER + SECURITY (xem VaiTro) truoc khi gan tien to.
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> roles = jwt.getClaimAsStringList("roles");
            return Stream.concat(
                    VaiTro.moRong(roles).stream().map(r -> "ROLE_" + r),
                    PermissionCatalog.hieuLuc(roles, jwt.getClaimAsStringList("perms")).stream()
                            .map(q -> "PERM_" + q.code()))
                    .<GrantedAuthority>map(SimpleGrantedAuthority::new)
                    .toList();
        });
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
