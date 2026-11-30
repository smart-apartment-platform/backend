package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.service.TrongCaService;
import vn.edu.srp.access.dto.TuanTraDto;

class TrongCaControllerTest {

    TrongCaService service = mock(TrongCaService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new TrongCaController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
        when(service.kiem(USER)).thenReturn(new TuanTraDto.TrongCa(true, true));
    }

    @Test
    void noiBoTheoDuongDan() throws Exception {
        mvc.perform(get("/internal/patrol/trong-ca/{id}", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(true))
                .andExpect(jsonPath("$.batBuoc").value(true));
    }

    @Test
    void cuaToiTheoHeader() throws Exception {
        mvc.perform(get("/security/patrol/me/trong-ca").header("X-User-Id", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(true));
    }
}
