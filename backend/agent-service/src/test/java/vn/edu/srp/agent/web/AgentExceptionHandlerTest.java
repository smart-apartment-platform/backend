package vn.edu.srp.agent.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.gateway.GatewayCallException;

class AgentExceptionHandlerTest {

    @RestController
    static class Boom {
        @GetMapping("/gw/{code}")
        String gw(@PathVariable int code) { throw new GatewayCallException(code, code == 403 ? "Ngoài ca trực" : "raw"); }

        @GetMapping("/upload")
        String upload() { throw new org.springframework.web.multipart.MaxUploadSizeExceededException(1_048_576); }

        @GetMapping("/rate")
        String rate() { throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, "nhanh", Map.of("Retry-After", "42")); }
    }

    MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).setControllerAdvice(new AgentExceptionHandler()).build();

    @Test
    void gateway401Giu401() throws Exception {
        mvc.perform(get("/gw/401")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại."));
    }

    @Test
    void gateway403GiuDetail() throws Exception {
        mvc.perform(get("/gw/403")).andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("Ngoài ca trực"));
    }

    @Test
    void gatewayKhacThanh503KhongLoDetail() throws Exception {
        for (String c : new String[] {"500", "503", "404"}) {
            mvc.perform(get("/gw/" + c)).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.detail").value("Hệ thống đang bận, thử lại sau."));
        }
    }

    @Test
    void fileQuaLonLa400KemLyDo() throws Exception {
        mvc.perform(get("/upload")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("File tối đa 1 MB."));
    }

    @Test
    void agentExceptionMangHeader() throws Exception {
        mvc.perform(get("/rate")).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "42"));
    }
}
