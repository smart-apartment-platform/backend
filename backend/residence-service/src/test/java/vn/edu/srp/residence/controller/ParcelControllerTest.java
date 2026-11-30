package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.ParcelService;

@WebMvcTest(ParcelController.class)
@ContextConfiguration(classes = { ParcelController.class, ApiExceptionHandler.class })
class ParcelControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ParcelService service;

    private final UUID guardId = UUID.randomUUID();

    private static ParcelResponse sample(String status) {
        return new ParcelResponse(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Tran Thi Nhan",
                "A1-101", 3, "Shopee", status, Instant.parse("2026-10-04T07:00:00Z"), null, null);
    }

    @Test
    void create_returns201WithBody() throws Exception {
        UUID residentId = UUID.randomUUID();
        when(service.create(eq(new CreateParcelRequest(residentId, 3, "Shopee")), eq("SECURITY"), eq(guardId)))
                .thenReturn(sample("WAITING"));

        mockMvc.perform(post("/parcels")
                        .header("X-Roles", "SECURITY").header("X-User-Id", guardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"residentId\":\"" + residentId + "\",\"quantity\":3,\"note\":\"Shopee\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.residentName").value("Tran Thi Nhan"));
    }

    @Test
    void create_zeroQuantityIs400AndServiceNotCalled() throws Exception {
        mockMvc.perform(post("/parcels")
                        .header("X-Roles", "SECURITY").header("X-User-Id", guardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"residentId\":\"" + UUID.randomUUID() + "\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());
        verify(service, never()).create(any(), any(), any());
    }

    @Test
    void list_bindsCommaSeparatedStatuses() throws Exception {
        UUID userId = UUID.randomUUID();
        when(service.list(eq("RESIDENT"), eq(userId), eq(List.of("WAITING", "REQUESTED")), isNull(), isNull(), isNull()))
                .thenReturn(new PageResponse<>(List.of(sample("REQUESTED")), 0, 20, 1, 1));

        mockMvc.perform(get("/parcels").param("status", "WAITING,REQUESTED")
                        .header("X-Roles", "RESIDENT").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void recipients_passesQuery() throws Exception {
        when(service.recipients("0901", "SECURITY")).thenReturn(List.of());

        mockMvc.perform(get("/parcels/recipients").param("query", "0901").header("X-Roles", "SECURITY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void handOver_conflictMapsTo409ProblemDetail() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.handOver(id, "SECURITY", guardId))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "don hang da duoc giao hoac da huy"));

        mockMvc.perform(post("/parcels/" + id + "/hand-over").header("X-Roles", "SECURITY").header("X-User-Id", guardId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("don hang da duoc giao hoac da huy"));
    }

    @Test
    void requestPickupAndCancel_routeToService() throws Exception {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(service.requestPickup(id, "RESIDENT", userId)).thenReturn(sample("REQUESTED"));
        when(service.cancel(id, "SECURITY", guardId)).thenReturn(sample("CANCELLED"));

        mockMvc.perform(post("/parcels/" + id + "/request-pickup").header("X-Roles", "RESIDENT").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        mockMvc.perform(post("/parcels/" + id + "/cancel").header("X-Roles", "SECURITY").header("X-User-Id", guardId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
