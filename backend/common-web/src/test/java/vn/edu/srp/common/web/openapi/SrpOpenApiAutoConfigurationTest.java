package vn.edu.srp.common.web.openapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(properties = {
        "srp.openapi.title=Demo Service API",
        "srp.openapi.description=Mô tả",
        "srp.openapi.server-url=/api/v1/demo"
})
@AutoConfigureMockMvc
class SrpOpenApiAutoConfigurationTest {

    @SpringBootApplication
    static class DemoApp {
        @RestController
        static class DemoController {
            @GetMapping("/items")
            String items(@RequestHeader("X-User-Id") String userId,
                         @RequestHeader(value = "X-Roles", required = false) String roles,
                         @RequestParam(required = false) String q) {
                return "ok";
            }
        }
    }

    @Autowired MockMvc mvc;

    @Test
    void apiDocsCoInfoServerBearerVaAnHeaderGateway() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Demo Service API"))
                .andExpect(jsonPath("$.info.description").value("Mô tả"))
                .andExpect(jsonPath("$.servers[0].url").value("/api/v1/demo"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray())
                // Chi con tham so q; X-User-Id / X-Roles do gateway dat nen bi an.
                .andExpect(jsonPath("$.paths['/items'].get.parameters.length()").value(1))
                .andExpect(jsonPath("$.paths['/items'].get.parameters[0].name").value("q"));
    }
}
