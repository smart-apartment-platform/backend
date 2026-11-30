package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.service.HouseholdPortalService;

@WebMvcTest(HouseholdPortalController.class)
@ContextConfiguration(classes = { HouseholdPortalController.class, ApiExceptionHandler.class })
class HouseholdPortalControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean HouseholdPortalService service;
    @MockitoBean HouseholdInviteService invites;

    @Test
    void dong_y_gui_dang_truong_form_multipart_duoc_doc() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        mockMvc.perform(multipart("/resident/household/members/{id}/faces", memberId)
                        .file(new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1}))
                        .param("dongY", "true")
                        .header("X-User-Id", userId))
                .andExpect(status().isOk());

        verify(service).dangKyKhuonMat(eq(userId), eq(memberId), anyList(), eq(Boolean.TRUE));
    }

    @Test
    void them_thanh_vien_cccd_sai_dinh_dang_thi_400() throws Exception {
        mockMvc.perform(post("/resident/household/members").header("X-User-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Be","relation":"CHILD","dob":"2018-01-01","gender":"MALE","idCard":"123"}
                                """))
                .andExpect(status().isBadRequest());
    }
}
