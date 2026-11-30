package vn.edu.srp.residence.dto;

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
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.service.OcrService;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

/** P1 #2: cai dat email thong bao — tang service. */
class NotificationSettingsServiceTest {
    ResidentRepository residents = mock(ResidentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ResidentService service = new ResidentService(residents, mock(ApartmentRepository.class), outbox,
            mock(ApartmentService.class), mock(OcrService.class));
    UUID uid = UUID.randomUUID();
    Resident r = new Resident("A", "A1", "A1-101", null, "a@x.vn", null, "MALE", "ACTIVE", LocalDate.now(), null);

    @Test @DisplayName("mac dinh bat; tat roi doc lai thay tat; khong phat su kien dong bo")
    void docVaGhi() {
        when(residents.findByUserId(uid)).thenReturn(Optional.of(r));
        assertThat(service.notificationSettings(uid)).isEqualTo(new NotificationSettings(true));
        assertThat(service.updateNotificationSettings(uid, false)).isEqualTo(new NotificationSettings(false));
        assertThat(r.isEmailNotifications()).isFalse();
        verifyNoInteractions(outbox);
    }

    @Test @DisplayName("tai khoan chua co ho so cu dan -> 404")
    void chuaCoHoSo() {
        when(residents.findByUserId(uid)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.notificationSettings(uid))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
