package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.service.ServiceRequestDetailService;

@WebMvcTest(ServiceRequestRatingController.class)
@ContextConfiguration(classes = { ServiceRequestRatingController.class, ApiExceptionHandler.class })
class ServiceRequestRatingControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ServiceRequestDetailService details;

    @Test
    void danhGiaHopLeGoiService() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        mockMvc.perform(post("/resident/requests/" + id + "/rating").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":5,\"comment\":\"tot\"}"))
                .andExpect(status().isOk());
        verify(details).rate(userId, id, new ResidentPortalDto.RateServiceRequest(5, "tot"));
    }

    @Test
    void saoNgoaiKhoangBiTuChoi() throws Exception {
        mockMvc.perform(post("/resident/requests/" + UUID.randomUUID() + "/rating").header("X-User-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":6}"))
                .andExpect(status().isBadRequest());
        verify(details, never()).rate(any(), any(), any());
    }
}
