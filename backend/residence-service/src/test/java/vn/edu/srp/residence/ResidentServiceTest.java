package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CccdOcrResult;
import vn.edu.srp.residence.dto.ConfirmCccdRequest;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu cu dan.
 *
 * <p>Ngoai rang buoc du lieu, bo test nay giu hai cam ket kien truc: moi thay doi deu ghi
 * mot su kien vao outbox (muc 5.5), va "chuyen di" la su kien RIENG chu khong lan vao
 * "cap nhat" — access-service can phan biet de thu hoi quyen ra vao.
 */
@ExtendWith(MockitoExtension.class)
class ResidentServiceTest {

    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @Mock OcrService ocrService;
    @InjectMocks ResidentService residentService;

    private Resident hoa;

    @BeforeEach
    void chuanBi() {
        // Mac dinh: can ho co trong danh muc. Rieng test "ma can ho khong ton tai" tu doi lai.
        lenient().when(apartments.existsByCode(any())).thenReturn(true);
        hoa = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
    }

    private static CreateResidentRequest yeuCauTao(String idCard, String gender, String status) {
        return new CreateResidentRequest("Nguyen Van A", "A1", "A1-101", "0901111111",
                "a@srp.local", idCard, gender, status, LocalDate.of(2024, 1, 1), null);
    }

    @Nested
    @DisplayName("Tao cu dan")
    class Tao {

        @Test
        @DisplayName("ghi ban ghi VA su kien resident.registered trong cung transaction")
        void ghiKemSuKien() {
            when(residents.existsByIdCard("001234567890")).thenReturn(false);
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            residentService.create(yeuCauTao("001234567890", "FEMALE", "ACTIVE"));

            ArgumentCaptor<ResidentEvent> sk = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(sk.capture());
            assertThat(sk.getValue().eventType()).isEqualTo("resident.registered");
            assertThat(sk.getValue().topic()).isEqualTo("resident.events");
        }

        @Test
        @DisplayName("CCCD da ton tai -> 409, khong ghi gi")
        void trungCccd() {
            when(residents.existsByIdCard("001234567890")).thenReturn(true);

            assertThatThrownBy(() -> residentService.create(yeuCauTao("001234567890", "FEMALE", "ACTIVE")))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("CCCD nay da co trong danh ba");

            verify(residents, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("gioi tinh la -> 400, chan truoc khi cham database")
        void gioiTinhLa() {
            assertThatThrownBy(() -> residentService.create(yeuCauTao("001234567890", "KHAC", "ACTIVE")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("gioi tinh khong hop le");

            verify(residents, never()).existsByIdCard(any());
        }

        @Test
        @DisplayName("trang thai la -> 400")
        void trangThaiLa() {
            assertThatThrownBy(() -> residentService.create(yeuCauTao("001234567890", "MALE", "DANG_NGHI")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("trang thai khong hop le");
        }

        @Test
        @DisplayName("ma can ho khong co trong danh muc -> 400, khong ghi gi")
        void maCanHoKhongTonTai() {
            when(apartments.existsByCode("Z9-999")).thenReturn(false);

            assertThatThrownBy(() -> residentService.create(new CreateResidentRequest(
                    "X", "Z9", "Z9-999", null, null, "001234567890", "MALE", "ACTIVE",
                    LocalDate.of(2024, 1, 1), null)))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("khong co trong danh muc");

            verify(residents, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("so dien thoai rong luu thanh null, khong luu chuoi rong")
        void dienThoaiRong() {
            when(residents.existsByIdCard(any())).thenReturn(false);
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            var kq = residentService.create(new CreateResidentRequest("X", "A1", "A1-101", "  ",
                    "  ", "001234567890", "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null));

            assertThat(kq.phone()).isNull();
            assertThat(kq.email()).isNull();
        }
    }

    @Nested
    @DisplayName("Cap nhat")
    class CapNhat {

        @Test
        @DisplayName("doi sang MOVED_OUT -> su kien resident.deactivated, KHONG phai updated")
        void chuyenDiLaSuKienRieng() {
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            residentService.update(hoa.getId(),
                    new UpdateResidentRequest(null, null, null, null, null, null, "MOVED_OUT", null, null));

            ArgumentCaptor<ResidentEvent> sk = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(sk.capture());
            assertThat(sk.getValue().eventType()).isEqualTo("resident.deactivated");
        }

        @Test
        @DisplayName("da MOVED_OUT roi ma gui lai MOVED_OUT -> chi la updated, khong bao chuyen di lan nua")
        void khongPhatLaiChuyenDi() {
            hoa.setStatus("MOVED_OUT");
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            residentService.update(hoa.getId(),
                    new UpdateResidentRequest(null, null, null, null, null, null, "MOVED_OUT", null, null));

            ArgumentCaptor<ResidentEvent> sk = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(sk.capture());
            assertThat(sk.getValue().eventType()).isEqualTo("resident.updated");
        }

        @Test
        @DisplayName("chi gui mot truong -> cac truong con lai giu nguyen")
        void capNhatMotPhan() {
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            var kq = residentService.update(hoa.getId(),
                    new UpdateResidentRequest("Nguyen Thi Hoa B", null, null, null, null, null, null, null, null));

            assertThat(kq.fullName()).isEqualTo("Nguyen Thi Hoa B");
            assertThat(kq.block()).isEqualTo("A1");
            assertThat(kq.apartmentCode()).isEqualTo("A1-101");
            assertThat(kq.idCard()).isEqualTo("001234567890");
        }

        @Test
        @DisplayName("khong tim thay -> 404")
        void khongTonTai() {
            UUID id = UUID.randomUUID();
            when(residents.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> residentService.update(id,
                    new UpdateResidentRequest("X", null, null, null, null, null, null, null, null)))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    @DisplayName("xoa -> phat resident.deleted (KHONG phai deactivated) va payload ghi MOVED_OUT")
    void xoaPhatSuKien() {
        when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

        residentService.delete(hoa.getId());

        ArgumentCaptor<ResidentEvent> sk = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(sk.capture());
        assertThat(sk.getValue().eventType()).isEqualTo("resident.deleted");
        // Ban ghi da bien mat: de status ACTIVE thi consumer mirror theo data.status se
        // danh dau nguoi vua bi xoa la dang hoat dong va khong bao gio thu hoi quyen.
        assertThat(sk.getValue().data().toString()).contains("MOVED_OUT");
        verify(residents).delete(hoa);
    }

    @Nested
    @DisplayName("Quyen xem danh ba")
    class QuyenXem {

        @Test
        @DisplayName("ADMIN va MANAGER xem duoc")
        void duocXem() {
            when(residents.findAllBy(any())).thenReturn(
                    new PageImpl<>(List.of(hoa), PageRequest.of(0, 20), 1));

            assertThat(residentService.list("ADMIN", null, null).items()).hasSize(1);
            assertThat(residentService.list("MANAGER,RESIDENT", null, null).items()).hasSize(1);
        }

        @Test
        @DisplayName("cu dan KHONG duoc dump CCCD ca toa nha -> 403")
        void cuDanBiChan() {
            assertThatThrownBy(() -> residentService.list("RESIDENT", null, null))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.FORBIDDEN);

            verify(residents, never()).findAllBy(any());
        }

        @Test
        @DisplayName("header vai tro rong hoac null -> 403, khong mac dinh cho qua")
        void thieuVaiTro() {
            assertThatThrownBy(() -> residentService.list(null, null, null)).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> residentService.list("", null, null)).isInstanceOf(ApiException.class);
        }
    }

    @Test
    @DisplayName("MOVED_OUT -> ACTIVE phat resident.reactivated, doi xung voi deactivated")
    void quayLaiPhatSuKienRieng() {
        hoa.setStatus("MOVED_OUT");
        when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

        residentService.update(hoa.getId(),
                new UpdateResidentRequest(null, null, null, null, null, null, "ACTIVE", null, null));

        ArgumentCaptor<ResidentEvent> sk = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(sk.capture());
        assertThat(sk.getValue().eventType()).isEqualTo("resident.reactivated");
    }

    @Nested
    @DisplayName("Xac thuc CCCD")
    class XacThucCccd {

        private final UUID userId = UUID.randomUUID();

        private CccdOcrResult ketQuaOcr(String citizenId) {
            return new CccdOcrResult(citizenId, "Nguyen Thi Hoa", LocalDate.of(2000, 1, 2),
                    "FEMALE", "VIET NAM", "Que quan", "Noi thuong tru",
                    LocalDate.of(2021, 4, 19), LocalDate.of(2029, 1, 2));
        }

        private ConfirmCccdRequest yeuCauXacNhan(String citizenId) {
            CccdOcrResult ocr = ketQuaOcr(citizenId);
            return new ConfirmCccdRequest(ocr.citizenId(), ocr.fullName(), ocr.dateOfBirth(),
                    ocr.gender(), ocr.nationality(), ocr.hometown(), ocr.address(),
                    ocr.issueDate(), ocr.expiryDate());
        }

        @Test
        @DisplayName("OCR the khac so da dang ky -> 409 va khong cho xac thuc")
        void ocrKhacCccdDaDangKy() {
            when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));
            when(ocrService.ocr(any())).thenReturn(ketQuaOcr("999999999999"));

            var frontImage = new MockMultipartFile("frontImage", "front.jpg", "image/jpeg", new byte[]{1});
            assertThatThrownBy(() -> residentService.ocrCccd(userId, frontImage, null))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("khong trung")
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.CONFLICT);

            assertThat(hoa.getVerificationStatus()).isEqualTo("VERIFICATION_FAILED");
        }

        @Test
        @DisplayName("xac nhan lai dung CCCD -> luu du lieu va VERIFIED")
        void xacNhanDungCccd() {
            when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));

            ResidentResponse result = residentService.confirmCccd(userId, yeuCauXacNhan(hoa.getIdCard()));

            assertThat(result.idCard()).isEqualTo(hoa.getIdCard());
            assertThat(hoa.getVerificationStatus()).isEqualTo("VERIFIED");
            assertThat(hoa.getHometown()).isEqualTo("Que quan");
        }

        @Test
        @DisplayName("OCR ten viet hoa khong dau -> giu ten co dau da dang ky")
        void ocrGiuTenCoDau() {
            hoa.setFullName("Nguyễn Thị Hoa");
            when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));
            when(ocrService.ocr(any())).thenReturn(new CccdOcrResult(
                    hoa.getIdCard(), "NGUYENTHIHOA", LocalDate.of(2000, 1, 2),
                    "FEMALE", "VIET NAM", "Que quan", "Noi thuong tru",
                    LocalDate.of(2021, 4, 19), LocalDate.of(2029, 1, 2)));

            var result = residentService.ocrCccd(userId,
                    new MockMultipartFile("frontImage", "front.jpg", "image/jpeg", new byte[]{1}), null);

            assertThat(result.fullName()).isEqualTo("Nguyễn Thị Hoa");
        }

        @Test
        @DisplayName("confirm ten khong dau -> khong ghi de mat dau ten da dang ky")
        void confirmGiuTenCoDau() {
            hoa.setFullName("Nguyễn Thị Hoa");
            when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));

            residentService.confirmCccd(userId, new ConfirmCccdRequest(
                    hoa.getIdCard(), "NGUYENTHIHOA", LocalDate.of(2000, 1, 2),
                    "FEMALE", "VIET NAM", "Que quan", "Noi thuong tru",
                    LocalDate.of(2021, 4, 19), LocalDate.of(2029, 1, 2)));

            assertThat(hoa.getFullName()).isEqualTo("Nguyễn Thị Hoa");
        }

        @Test
        @DisplayName("xac nhan khac CCCD -> 409 va khong doi trang thai")
        void xacNhanKhacCccd() {
            when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));

            assertThatThrownBy(() -> residentService.confirmCccd(userId, yeuCauXacNhan("999999999999")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("khong trung")
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.CONFLICT);

            assertThat(hoa.getVerificationStatus()).isEqualTo("NOT_VERIFIED");
            assertThat(hoa.getDateOfBirth()).isNull();
        }
    }
}
