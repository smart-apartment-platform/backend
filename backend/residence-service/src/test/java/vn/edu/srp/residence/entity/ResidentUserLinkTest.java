package vn.edu.srp.residence.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.service.OcrService;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

class ResidentUserLinkTest {

    ResidentRepository residents = mock(ResidentRepository.class);
    ApartmentRepository apartments = mock(ApartmentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ApartmentService apartmentService = mock(ApartmentService.class);
    OcrService ocrService = mock(OcrService.class);
    ResidentService service = new ResidentService(residents, apartments, outbox, apartmentService, ocrService);
    ObjectMapper json = new ObjectMapper();

    CreateResidentRequest req() {
        return new CreateResidentRequest("Nguyen Van A", "A1", "A1-101", null,
                "a@srp.local", "012345678901", "MALE", "ACTIVE", LocalDate.now(), null);
    }

    @BeforeEach
    void setUp() {
        when(apartments.existsByCode("A1-101")).thenReturn(true);
        when(residents.existsByIdCard(any())).thenReturn(false);
        when(residents.save(any(Resident.class))).thenAnswer(a -> a.getArgument(0));
    }

    @Test
    @DisplayName("taoTuTaiKhoan gan userId vao ban ghi cu dan")
    void createFromAccount_setsUserId() {
        UUID userId = UUID.randomUUID();

        service.createFromAccount(req(), userId);

        ArgumentCaptor<Resident> captor = ArgumentCaptor.forClass(Resident.class);
        verify(residents).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
        // Pin duong nay: neu ai do chuyen loi goi dong bo tu taoTuTaiKhoan sang create(),
        // duong tu identity-service (goi thang taoTuTaiKhoan) se mat dong bo ma test nao
        // cung xanh, vi test kia chi drive qua create().
        verify(apartmentService).syncStatus("A1-101");
    }

    @Test
    @DisplayName("payload resident.events mang userId de billing dung lam khoa")
    void event_carries_userId() throws Exception {
        UUID userId = UUID.randomUUID();

        service.createFromAccount(req(), userId);

        ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(captor.capture());
        String payload = json.writeValueAsString(captor.getValue().data());
        assertThat(json.readTree(payload).path("userId").asText()).isEqualTo(userId.toString());
    }

    @Test
    @DisplayName("create() thuong khong co userId -> null, khong vo")
    void create_without_userId() {
        service.create(req());

        ArgumentCaptor<Resident> captor = ArgumentCaptor.forClass(Resident.class);
        verify(residents).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isNull();
    }
}
