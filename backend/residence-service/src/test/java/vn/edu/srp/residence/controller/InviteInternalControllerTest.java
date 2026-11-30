package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.HouseholdInviteService;

/** Hop dong JSON ma identity-service (MaMoiClient) doc. */
@WebMvcTest(InviteInternalController.class)
@ContextConfiguration(classes = { InviteInternalController.class, ApiExceptionHandler.class })
class InviteInternalControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean HouseholdInviteService invites;

    @Test
    void ma_sai_tra_hop_le_false_kem_ly_do() throws Exception {
        when(invites.kiemTra("R94E5RQ8FC", LocalDate.of(2004, 11, 30))).thenReturn("ma moi hoac ngay sinh khong dung");

        mockMvc.perform(post("/resident/internal/invites/kiem-tra").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"R94E5RQ8FC\",\"ngaySinh\":\"2004-11-30\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hopLe").value(false))
                .andExpect(jsonPath("$.lyDo").value("ma moi hoac ngay sinh khong dung"));
    }

    @Test
    void ma_dung_tra_hop_le_true() throws Exception {
        mockMvc.perform(post("/resident/internal/invites/kiem-tra").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"R94E5RQ8FC\",\"ngaySinh\":\"2019-10-06\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hopLe").value(true));
    }
}
