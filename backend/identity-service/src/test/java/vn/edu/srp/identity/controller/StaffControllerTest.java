package vn.edu.srp.identity.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.identity.dto.StaffMember;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.identity.exception.ApiExceptionHandler;
import vn.edu.srp.identity.config.SecurityConfig;
import vn.edu.srp.identity.service.UserService;

/** P0-1b: GET /staff tra mang StaffMember. Phan quyen (ADMIN/MANAGER) nam o gateway. */
@WebMvcTest(StaffController.class)
@ContextConfiguration(classes = { StaffController.class, ApiExceptionHandler.class, SecurityConfig.class })
class StaffControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    UserService userService;

    @Test
    @DisplayName("GET /staff -> 200, mang {id, username, fullName, roles}")
    void listStaff() throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
        when(userService.listStaff()).thenReturn(List.of(
                new StaffMember(id, "baove01", "Nguyễn Văn A", List.of("SECURITY"))));

        mockMvc.perform(get("/staff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].username").value("baove01"))
                .andExpect(jsonPath("$[0].fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$[0].roles[0]").value("SECURITY"))
                .andExpect(jsonPath("$[0].email").doesNotExist());
    }
}
