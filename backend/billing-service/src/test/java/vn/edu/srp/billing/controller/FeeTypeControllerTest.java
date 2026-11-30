package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;

@WebMvcTest(FeeTypeController.class)
@ContextConfiguration(classes = { FeeTypeController.class, ApiExceptionHandler.class })
class FeeTypeControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean FeeTypeRepository feeTypes;

    @Test @DisplayName("MANAGER xem danh muc loai phi kem don gia va co active (ca loai da tat, de bat lai duoc)")
    void manager_xemDanhMuc() throws Exception {
        FeeType tat = new FeeType("OTHER", "Phi khac", "lan", 0);
        tat.update("Phi khac", "lan", 0, false);
        when(feeTypes.findAll()).thenReturn(List.of(
                new FeeType("ELECTRIC", "Tien dien", "kWh", 3_500), tat));

        mockMvc.perform(get("/fee-types").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ELECTRIC"))
                .andExpect(jsonPath("$[0].name").value("Tien dien"))
                .andExpect(jsonPath("$[0].unit").value("kWh"))
                .andExpect(jsonPath("$[0].unitPrice").value(3_500))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].code").value("OTHER"))
                .andExpect(jsonPath("$[1].active").value(false));
        verify(feeTypes, never()).findByActiveTrue();
    }

    @Test @DisplayName("ADMIN (da mo rong) cung thay ca loai da tat")
    void admin_xemTatCa() throws Exception {
        when(feeTypes.findAll()).thenReturn(List.of(new FeeType("ELECTRIC", "Tien dien", "kWh", 3_500)));
        mockMvc.perform(get("/fee-types").header("X-Roles", "ADMIN,MANAGER,SECURITY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(true));
        verify(feeTypes).findAll();
    }

    @Test @DisplayName("RESIDENT -> 403")
    void resident_403() throws Exception {
        mockMvc.perform(get("/fee-types").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(feeTypes);
    }

    // --- P0-2: PUT /fee-types/{code} ------------------------------------------------

    private static final String BODY = """
            {"name":"Phí điện","unit":"kWh","unitPrice":3500,"active":true}""";

    @Test @DisplayName("PUT: MANAGER sua don gia -> 200, tra FeeType moi va luu xuong")
    void put_suaDonGia() throws Exception {
        FeeType f = new FeeType("ELECTRIC", "Phi dien", "kWh", 0);
        when(feeTypes.findById("ELECTRIC")).thenReturn(Optional.of(f));
        when(feeTypes.save(any(FeeType.class))).thenAnswer(a -> a.getArgument(0));

        mockMvc.perform(put("/fee-types/ELECTRIC").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("ELECTRIC"))
                .andExpect(jsonPath("$.name").value("Phí điện"))
                .andExpect(jsonPath("$.unit").value("kWh"))
                .andExpect(jsonPath("$.unitPrice").value(3500))
                .andExpect(jsonPath("$.active").value(true));

        verify(feeTypes).save(f);
        assertThat(f.getUnitPrice()).isEqualTo(3500);
        assertThat(f.getName()).isEqualTo("Phí điện");
    }

    @Test @DisplayName("PUT: ADMIN tat loai phi (active=false) -> 200")
    void put_adminTat() throws Exception {
        FeeType f = new FeeType("OTHER", "Phi khac", "lan", 0);
        when(feeTypes.findById("OTHER")).thenReturn(Optional.of(f));
        when(feeTypes.save(any(FeeType.class))).thenAnswer(a -> a.getArgument(0));

        mockMvc.perform(put("/fee-types/OTHER").header("X-Roles", "ADMIN,MANAGER,SECURITY")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Phi khac\",\"unit\":\"lan\",\"unitPrice\":0,\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(f.isActive()).isFalse();
    }

    @Test @DisplayName("PUT: RESIDENT -> 403, khong cham repository")
    void put_resident403() throws Exception {
        mockMvc.perform(put("/fee-types/ELECTRIC").header("X-Roles", "RESIDENT")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(feeTypes);
    }

    @Test @DisplayName("PUT: ma loai phi khong ton tai -> 404")
    void put_khongTonTai404() throws Exception {
        when(feeTypes.findById("XYZ")).thenReturn(Optional.empty());
        mockMvc.perform(put("/fee-types/XYZ").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
        verify(feeTypes, never()).save(any());
    }

    @Test @DisplayName("PUT: don gia am / thieu truong / ten qua dai -> 400")
    void put_khongHopLe400() throws Exception {
        for (String body : List.of(
                "{\"name\":\"Phi dien\",\"unit\":\"kWh\",\"unitPrice\":-1,\"active\":true}",
                "{\"name\":\"Phi dien\",\"unit\":\"kWh\",\"unitPrice\":3500}",
                "{\"name\":\"Phi dien\",\"unit\":\"kWh\",\"active\":true}",
                "{\"name\":\"\",\"unit\":\"kWh\",\"unitPrice\":1,\"active\":true}",
                "{\"name\":\"" + "x".repeat(101) + "\",\"unit\":\"kWh\",\"unitPrice\":1,\"active\":true}",
                "{\"name\":\"Phi dien\",\"unit\":\"" + "u".repeat(21) + "\",\"unitPrice\":1,\"active\":true}")) {
            mockMvc.perform(put("/fee-types/ELECTRIC").header("X-Roles", "MANAGER")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(feeTypes, never()).save(any());
    }
}
