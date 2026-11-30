package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.NotificationSettings;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.ResidentService;

@WebMvcTest(NotificationSettingsController.class)
@ContextConfiguration(classes = { NotificationSettingsController.class, ApiExceptionHandler.class })
class NotificationSettingsControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean ResidentService service;
    UUID uid = UUID.randomUUID();

    @Test
    void getPut() throws Exception {
        when(service.notificationSettings(uid)).thenReturn(new NotificationSettings(true));
        mockMvc.perform(get("/resident/notification-settings").header("X-User-Id", uid))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailEnabled").value(true));

        when(service.updateNotificationSettings(uid, false)).thenReturn(new NotificationSettings(false));
        mockMvc.perform(put("/resident/notification-settings").header("X-User-Id", uid)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailEnabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailEnabled").value(false));
        verify(service).updateNotificationSettings(uid, false);
    }

    @Test
    void thieuTruong400() throws Exception {
        mockMvc.perform(put("/resident/notification-settings").header("X-User-Id", uid)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
