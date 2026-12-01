package vn.edu.srp.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PresetQuestionServiceTest {
    @Test
    void plateLookupSendsInstantBoundsForTheVietnameseDay() {
        var gateway = mock(GatewayClient.class);
        var user = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer test");
        when(gateway.get(eq(user), any(URI.class))).thenReturn(JsonNodeFactory.instance.arrayNode());

        var answer = new PresetQuestionService(gateway)
                .answer("Tra cứu biển số 51A-12345", user, Set.of("tra_bien_so"));

        var uri = ArgumentCaptor.forClass(URI.class);
        verify(gateway).get(eq(user), uri.capture());
        var params = Arrays.stream(uri.getValue().getQuery().split("&"))
                .map(value -> value.split("=", 2))
                .collect(Collectors.toMap(pair -> pair[0], pair -> pair[1]));
        assertThat(params.get("query")).isEqualTo("51A12345");
        Instant from = Instant.parse(params.get("from"));
        Instant to = Instant.parse(params.get("to"));
        assertThat(from.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(Duration.between(from, to)).isEqualTo(Duration.ofDays(1));
        assertThat(answer.status()).isEqualTo("OK");
        assertThat(answer.reply()).contains("chưa tìm thấy", "51A-12345");
    }

    @Test
    void cauHoiNhieuYKhongTraLoiPresetDeLlmGoiDuTool() {
        var gateway = mock(GatewayClient.class);
        var user = new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer test");

        var answer = new PresetQuestionService(gateway).answer(
                "Tháng này tôi còn nợ bao nhiêu? Yêu cầu dịch vụ gần nhất của tôi xử lý tới đâu?",
                user, Set.of("hoa_don_cua_toi", "yeu_cau_cua_toi"));

        assertThat(answer).isNull();
        verifyNoInteractions(gateway);
    }

    @Test
    void taiKhoanBiKhoaLaTaiKhoanEnabledFalse() throws Exception {
        var gateway = mock(GatewayClient.class);
        var user = new RequestUser(UUID.randomUUID(), Set.of("ADMIN"), Set.of(), "Bearer test");
        when(gateway.get(eq(user), eq("/api/v1/identity/users?size=200"))).thenReturn(new ObjectMapper().readTree("""
                {"items":[
                  {"username":"long.dinh","fullName":"Đinh Hoàng Long","roles":["SECURITY"],"enabled":true},
                  {"username":"demo.baove","fullName":"Bảo Vệ Demo","roles":["SECURITY"],"enabled":false}
                ],"total":2}"""));

        var answer = new PresetQuestionService(gateway)
                .answer("Tài khoản nào đang bị khóa?", user, Set.of("thong_ke_tai_khoan"));

        assertThat(answer.status()).isEqualTo("OK");
        assertThat(answer.reply()).contains("1 tài khoản", "demo.baove", "Bảo Vệ Demo").doesNotContain("long.dinh");
    }

    @Test
    void lenhKhoaMoKhoaTaiKhoanKhongBiPresetChanDeLlmSoanThe() {
        var gateway = mock(GatewayClient.class);
        var user = new RequestUser(UUID.randomUUID(), Set.of("ADMIN"), Set.of(), "Bearer test");
        var svc = new PresetQuestionService(gateway);

        assertThat(svc.answer("Mở khóa tài khoản demo.baove", user, Set.of("thong_ke_tai_khoan"))).isNull();
        assertThat(svc.answer("Khóa tài khoản demo.baove", user, Set.of("thong_ke_tai_khoan"))).isNull();
        verifyNoInteractions(gateway);
    }

    @Test
    void xoaCuDanHomQuaChiDemLanThanhCong() {
        var gateway = mock(GatewayClient.class);
        var user = new RequestUser(UUID.randomUUID(), Set.of("ADMIN"), Set.of(), "Bearer test");
        when(gateway.get(eq(user), any(URI.class))).thenReturn(JsonNodeFactory.instance.objectNode());

        new PresetQuestionService(gateway).answer("Hôm qua ai xóa cư dân?", user, Set.of("tra_nhat_ky"));

        var uri = ArgumentCaptor.forClass(URI.class);
        verify(gateway).get(eq(user), uri.capture());
        assertThat(uri.getValue().getQuery()).contains("status=success");
    }

    @Test
    void motCauHoiThiVanTraLoiPreset() {
        assertThat(PresetQuestionService.nhieuY("Tháng này tôi còn nợ bao nhiêu?")).isFalse();
        assertThat(PresetQuestionService.nhieuY("Tháng này tôi còn nợ bao nhiêu?  ")).isFalse();
        assertThat(PresetQuestionService.nhieuY("Tra cứu biển số 51A-123.45")).isFalse();
        assertThat(PresetQuestionService.nhieuY("Còn nợ bao nhiêu?\nYêu cầu tới đâu")).isTrue();
    }
}
