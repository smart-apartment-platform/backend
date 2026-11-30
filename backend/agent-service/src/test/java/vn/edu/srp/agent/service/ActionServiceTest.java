package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.ConversationStore;
import vn.edu.srp.agent.repository.PendingActionStore;

class ActionServiceTest {

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    AiAccessChecker access = mock(AiAccessChecker.class);
    ConversationStore sink = mock(ConversationStore.class);
    ActionService svc = new ActionService(store, gw, access, sink);
    UUID chu = UUID.randomUUID();
    RequestUser u = new RequestUser(chu, Set.of("RESIDENT"), Set.of(), "Bearer x");
    ObjectMapper om = new ObjectMapper();

    private PendingAction a(UUID owner) {
        return new PendingAction("a1", owner, "c1", "soan_dang_ky_khach", "POST", "/api/v1/residence/visitors",
                om.createObjectNode().put("fullName", "Minh"), "Đăng ký khách", List.of(), Instant.now(), null);
    }

    @Test
    void xacNhanGoiApiThatBangTokenNguoiDung() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(eq(u), eq(HttpMethod.POST), eq("/api/v1/residence/visitors"), any(), eq("a1"))).thenReturn(om.createObjectNode().put("id", "v1"));
        var r = svc.confirm(u, "a1");
        assertThat(r.ok()).isTrue();
    }

    @Test
    void khacNguoiLa403VaKhongGoiApi() {
        when(store.peek("a1")).thenReturn(Optional.of(a(UUID.randomUUID())));
        assertThatThrownBy(() -> svc.confirm(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("403 FORBIDDEN");
        verify(gw, never()).send(any(), any(), any(String.class), any(), any());
    }

    @Test
    void hetHanLa410() {
        when(store.peek("a1")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> svc.confirm(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("410 GONE");
    }

    @Test
    void apiLoiTraOkFalseKemCauDeHieu() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(any(), any(), any(String.class), any(), any())).thenThrow(new GatewayCallException(409, "khung gio nay da co nguoi dat"));
        var r = svc.confirm(u, "a1");
        assertThat(r.ok()).isFalse();
        assertThat(r.message()).contains("khung gio nay da co nguoi dat");
    }

    @Test
    void loi5xxKhongLoChiTietNoiBo() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(any(), any(), any(String.class), any(), any())).thenThrow(new GatewayCallException(503, "ResourceAccessException: I/O error"));
        var r = svc.confirm(u, "a1");
        assertThat(r.message()).contains("hệ thống đang bận").doesNotContain("Exception");
    }

    @Test
    void biKhoaAiThiKhongXacNhanHayHuyDuocTheConHan() {
        when(access.requireEnabled(u)).thenThrow(new AgentException(HttpStatus.FORBIDDEN, "Tài khoản của bạn đã bị khóa trợ lý AI."));
        assertThatThrownBy(() -> svc.confirm(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("403 FORBIDDEN");
        assertThatThrownBy(() -> svc.cancel(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("403 FORBIDDEN");
        verify(store, never()).take(any());
        verify(gw, never()).send(any(), any(), any(String.class), any(), any());
    }

    @Test
    void huyThuaXacNhanChayTruocThi410VaKhongGhiDaHuy() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.empty());   // confirm vua GETDEL xong
        assertThatThrownBy(() -> svc.cancel(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("410 GONE");
        verify(sink, never()).appendActionResult(any(), any(), any());
    }

    private PendingAction gom(String... ngay) {
        var loat = java.util.Arrays.stream(ngay).map(n -> new PendingAction.Goi("POST", "/api/v1/x/" + n, om.createObjectNode(), n)).toList();
        return new PendingAction("a1", chu, "c1", "soan_phan_cong_ca_truc", null, null, null, "Phân công ca trực", List.of(), Instant.now(), loat);
    }

    @Test
    void theGomChayTungLenhLoiMotDongVanChayTiep() {
        when(store.peek("a1")).thenReturn(Optional.of(gom("d1", "d2", "d3")));
        when(store.take("a1")).thenReturn(Optional.of(gom("d1", "d2", "d3")));
        when(gw.send(any(), eq(HttpMethod.POST), eq("/api/v1/x/d2"), any(), any())).thenThrow(new GatewayCallException(409, "bao ve da duoc phan cong"));
        var r = svc.confirm(u, "a1");
        verify(gw).send(any(), any(), eq("/api/v1/x/d3"), any(), eq("a1-2"));
        assertThat(r.ok()).isFalse();
        assertThat(r.message()).contains("2/3 thành công").contains("d2: bao ve da duoc phan cong");
    }

    @Test
    void theGomBi403ThiDungLuon() {
        when(store.peek("a1")).thenReturn(Optional.of(gom("d1", "d2", "d3")));
        when(store.take("a1")).thenReturn(Optional.of(gom("d1", "d2", "d3")));
        when(gw.send(any(), any(), eq("/api/v1/x/d1"), any(), any())).thenThrow(new GatewayCallException(403, null));
        var r = svc.confirm(u, "a1");
        verify(gw, never()).send(any(), any(), eq("/api/v1/x/d2"), any(), any());
        assertThat(r.message()).startsWith("Chưa thực hiện được").contains("2 thao tác còn lại chưa chạy");
    }

    @Test
    void theGomThanhCongBaoSoThaoTac() {
        when(store.peek("a1")).thenReturn(Optional.of(gom("d1", "d2")));
        when(store.take("a1")).thenReturn(Optional.of(gom("d1", "d2")));
        var r = svc.confirm(u, "a1");
        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Đã thực hiện: Phân công ca trực (2 thao tác).");
    }

    @Test
    void huyLayTheNguyenTuRoiGhiDaHuy() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        svc.cancel(u, "a1");
        verify(sink).appendActionResult("c1", chu, "Đã hủy: Đăng ký khách.");
    }

    @Test
    void ngoaiCaTrucBaoDungLyDo() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(any(), any(), any(String.class), any(), any())).thenThrow(new GatewayCallException(403, "ban khong trong ca truc, chi xem duoc"));
        assertThat(svc.confirm(u, "a1").message()).contains("ngoài ca trực");
    }
}
