package vn.edu.srp.gateway.config;

import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * Swagger UI duy nhat cua he thong tai /api/v1/docs (springdoc webflux-ui, cau hinh trong
 * application.yml). Moi tai nguyen UI nam duoi /api/v1/docs/ de di duoc qua nginx (chi proxy /api/).
 * Danh sach dich vu trong dropdown: springdoc.swagger-ui.urls -> /api/v1/<dich vu>/v3/api-docs.
 */
@Configuration
public class ApiDocsConfig {

    /** Trang UI that cua springdoc: {@code <thu muc cua swagger-ui.path>/swagger-ui/index.html}. */
    static final String UI_INDEX = "/api/v1/docs/swagger-ui/index.html";

    /** GET khong can token: UI + OpenAPI JSON cua tung dich vu (qua route StripPrefix=3). */
    static final String[] PUBLIC_DOCS_PATHS = {
            "/api/v1/docs",
            "/api/v1/docs/**",
            "/api/v1/identity/v3/api-docs",
            "/api/v1/residence/v3/api-docs",
            "/api/v1/access/v3/api-docs",
            "/api/v1/billing/v3/api-docs",
            "/api/v1/agent/v3/api-docs"
    };

    /** Duong ngan /api/v1/docs (springdoc chi map swagger-ui.path) -> trang UI. */
    @Bean
    RouterFunction<ServerResponse> apiDocsRedirect() {
        return RouterFunctions.route()
                .GET("/api/v1/docs", req -> ServerResponse.temporaryRedirect(URI.create(UI_INDEX)).build())
                .build();
    }
}
