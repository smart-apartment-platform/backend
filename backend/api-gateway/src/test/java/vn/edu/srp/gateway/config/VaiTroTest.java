package vn.edu.srp.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class VaiTroTest {

    @Test
    @DisplayName("ADMIN duoc them MANAGER va SECURITY, khong them RESIDENT")
    void adminDuocMoRong() {
        assertThat(VaiTro.moRong(List.of("ADMIN"))).containsExactly("ADMIN", "MANAGER", "SECURITY");
    }

    @Test
    @DisplayName("vai tro khac giu nguyen, khong trung lap")
    void vaiTroKhacGiuNguyen() {
        assertThat(VaiTro.moRong(List.of("MANAGER"))).containsExactly("MANAGER");
        assertThat(VaiTro.moRong(List.of("ADMIN", "SECURITY"))).containsExactly("ADMIN", "SECURITY", "MANAGER");
        assertThat(VaiTro.moRong(null)).isEmpty();
    }
}
