package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.exception.ApiException;

/** Luat chuyen trang thai cua mot ca khan cap (spec muc 4). */
class EmergencyTest {

    private static Emergency moi() {
        return new Emergency(EmergencyType.FIRE, "bep chay", "A1-101", "A1", (short) 1,
                UUID.randomUUID(), "Nguyen Van A", "0901111111");
    }

    @Test
    void caMoiLaNewVaChuaCoThoiGian() {
        Emergency e = moi();
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.NEW);
        assertThat(e.responseSeconds()).isNull();
        assertThat(e.handleSeconds()).isNull();
    }

    @Test
    void tiepNhanRoiDongCaGhiDuMoc() {
        Emergency e = moi();
        UUID guard = UUID.randomUUID();

        e.acknowledge(guard);
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.ACKNOWLEDGED);
        assertThat(e.getAcknowledgedBy()).isEqualTo(guard);
        assertThat(e.responseSeconds()).isNotNull().isGreaterThanOrEqualTo(0);

        e.resolve(guard, "da dap tat");
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.RESOLVED);
        assertThat(e.getResolvedBy()).isEqualTo(guard);
        assertThat(e.getResolutionNote()).isEqualTo("da dap tat");
        assertThat(e.handleSeconds()).isNotNull().isGreaterThanOrEqualTo(0);
    }

    @Test
    void tiepNhanHaiLan_409() {
        Emergency e = moi();
        e.acknowledge(UUID.randomUUID());
        assertThatThrownBy(() -> e.acknowledge(UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void dongCaKhiChuaTiepNhan_409() {
        Emergency e = moi();
        assertThatThrownBy(() -> e.resolve(UUID.randomUUID(), null))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void huyChiKhiNew() {
        Emergency e = moi();
        e.cancel();
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.CANCELLED);
        assertThat(e.getCancelledAt()).isNotNull();

        Emergency daTiepNhan = moi();
        daTiepNhan.acknowledge(UUID.randomUUID());
        assertThatThrownBy(daTiepNhan::cancel)
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void ghiChuRongThanhNull() {
        Emergency e = new Emergency(EmergencyType.OTHER, "   ", "A1-101", "A1", null,
                UUID.randomUUID(), "Nguyen Van A", null);
        assertThat(e.getNote()).isNull();
    }
}
