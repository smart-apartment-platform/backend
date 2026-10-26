package vn.edu.srp.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class PermissionCatalogTest {

    @Test
    @DisplayName("danh muc co dung 7 ma cua contract")
    void bayMa() {
        assertThat(PermissionCatalog.TAT_CA).extracting(PermissionCatalog.Quyen::code).containsExactly(
                "REQUEST_MANAGE", "NOTIFICATION_SEND", "PATROL_CONFIG", "DOOR_CONTROL",
                "CAMERA_MANAGE", "INCIDENT_HANDLE", "PARCEL_HANDLE");
    }

    @Test
    @DisplayName("hieu luc: bo ma la va ma khong cap duoc cho vai tro cua token")
    void hieuLucLoc() {
        assertThat(PermissionCatalog.hieuLuc(List.of("SECURITY"), List.of("REQUEST_MANAGE", "FOO", "DOOR_CONTROL")))
                .extracting(PermissionCatalog.Quyen::code).containsExactly("REQUEST_MANAGE");
        assertThat(PermissionCatalog.hieuLuc(List.of("RESIDENT"), List.of("DOOR_CONTROL", "PARCEL_HANDLE"))).isEmpty();
        assertThat(PermissionCatalog.hieuLuc(List.of("MANAGER"), null)).isEmpty();
        assertThat(PermissionCatalog.hieuLuc(null, List.of("DOOR_CONTROL"))).isEmpty();
    }

    @Test
    @DisplayName("dong vai: chi them actsAs khi duong + phuong thuc khop quyen")
    void dongVai() {
        var cua = PermissionCatalog.hieuLuc(List.of("MANAGER"), List.of("DOOR_CONTROL"));
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.POST, "/api/v1/access/security/doors/x/open"))
                .containsExactly("SECURITY");
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.GET, "/api/v1/access/security/doors")).containsExactly("SECURITY");
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.GET, "/api/v1/access/security/gates")).containsExactly("SECURITY");
        // DOOR_CONTROL chi DOC cong; ghi cong la CAMERA_MANAGE.
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.PUT, "/api/v1/access/security/gates/1")).isEmpty();
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.POST, "/api/v1/access/security/incidents")).isEmpty();
        assertThat(PermissionCatalog.dongVai(cua, HttpMethod.GET, "/api/v1/access/security/doorsx")).isEmpty();

        var yeuCau = PermissionCatalog.hieuLuc(List.of("SECURITY"), List.of("REQUEST_MANAGE"));
        assertThat(PermissionCatalog.dongVai(yeuCau, HttpMethod.PATCH, "/api/v1/residence/resident/admin/requests/1"))
                .containsExactly("MANAGER");
        assertThat(PermissionCatalog.dongVai(yeuCau, HttpMethod.GET, "/api/v1/identity/staff")).containsExactly("MANAGER");
        assertThat(PermissionCatalog.dongVai(yeuCau, HttpMethod.POST, "/api/v1/identity/staff")).isEmpty();
        assertThat(PermissionCatalog.dongVai(yeuCau, HttpMethod.GET, "/api/v1/residence/resident/admin/notifications")).isEmpty();
    }
}
