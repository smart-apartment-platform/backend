package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(FeeTypeController.class)
@ContextConfiguration(classes = { FeeTypeController.class, ApiExceptionHandler.class })
class FeeTypeControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean FeeTypeRepository feeTypes;

    @Test @DisplayName("MANAGER xem danh muc loai phi kem don gia (goi y don gia dien/nuoc)")
    void manager_xemDanhMuc() throws Exception {
        when(feeTypes.findByActiveTrue()).thenReturn(List.of(new FeeType("ELECTRIC", "Tien dien", "kWh", 3_500)));

        mockMvc.perform(get("/fee-types").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ELECTRIC"))
                .andExpect(jsonPath("$[0].unit").value("kWh"))
                .andExpect(jsonPath("$[0].unitPrice").value(3_500));
    }

    @Test @DisplayName("RESIDENT -> 403")
    void resident_403() throws Exception {
        mockMvc.perform(get("/fee-types").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(feeTypes);
    }
}
