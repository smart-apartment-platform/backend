package vn.edu.srp.common.web.openapi;

import java.util.Set;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Tai lieu OpenAPI chung cho moi dich vu MVC, bat khi dich vu khai bao {@code srp.openapi.title}.
 *
 * <ul>
 *   <li>{@code servers} = duong dan qua Gateway ({@code srp.openapi.server-url}, vd /api/v1/residence)
 *       de "Try it out" tu Swagger UI o Gateway goi dung route.</li>
 *   <li>Bearer JWT toan cuc: Gateway verify token roi moi dat header danh tinh.</li>
 *   <li>An cac header danh tinh (X-User-Id, X-Roles...) — Gateway tu dat tu JWT va xoa ban client
 *       gui len, nen hien chung tren tai lieu chi gay hieu nham.</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnClass(OpenAPI.class)
@ConditionalOnProperty(prefix = "srp.openapi", name = "title")
public class SrpOpenApiAutoConfiguration {

    static final String BEARER = "bearerAuth";

    /** Header do Gateway dat tu JWT (so sanh khong phan biet hoa thuong). */
    static final Set<String> GATEWAY_HEADERS = Set.of("x-user-id", "x-roles", "x-perms", "x-username");

    @Bean
    OpenAPI srpOpenApi(@Value("${srp.openapi.title}") String title,
                       @Value("${srp.openapi.description:}") String description,
                       @Value("${srp.openapi.version:v1}") String version,
                       @Value("${srp.openapi.server-url:}") String serverUrl) {
        OpenAPI api = new OpenAPI()
                .info(new Info().title(title).version(version).description(description))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                        .description("Access token lay tu POST /api/v1/identity/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
        if (!serverUrl.isBlank()) {
            api.addServersItem(new Server().url(serverUrl).description("Qua API Gateway"));
        }
        return api;
    }

    @Bean
    GlobalOperationCustomizer anHeaderGateway() {
        return (operation, handlerMethod) -> {
            if (operation.getParameters() != null) {
                operation.getParameters().removeIf(p -> "header".equals(p.getIn())
                        && p.getName() != null && GATEWAY_HEADERS.contains(p.getName().toLowerCase()));
                if (operation.getParameters().isEmpty()) {
                    operation.setParameters(null);
                }
            }
            return operation;
        };
    }
}
