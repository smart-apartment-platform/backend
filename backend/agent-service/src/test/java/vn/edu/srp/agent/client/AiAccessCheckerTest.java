package vn.edu.srp.agent.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;

class AiAccessCheckerTest {

    GatewayClient gw = mock(GatewayClient.class);
    AiAccessChecker checker = new AiAccessChecker(gw);
    RequestUser u = new RequestUser(UUID.randomUUID(), Set.of("ADMIN"), Set.of(), "Bearer cua-nguoi-khac");

    private void me(String json) throws Exception {
        when(gw.get(any(), eq("/api/v1/identity/auth/me"))).thenReturn(new ObjectMapper().readTree(json));
    }

    @Test
    void xUserIdKhongKhopChuTokenLa401() throws Exception {
        me("{\"userId\":\"" + UUID.randomUUID() + "\",\"username\":\"khac\",\"aiAgentEnabled\":true}");
        assertThatThrownBy(() -> checker.me(u)).isInstanceOf(AgentException.class).extracting("status").hasToString("401 UNAUTHORIZED");
    }

    @Test
    void thieuUserIdLa401() throws Exception {
        me("{\"username\":\"khac\"}");
        assertThatThrownBy(() -> checker.me(u)).isInstanceOf(AgentException.class).extracting("status").hasToString("401 UNAUTHORIZED");
    }

    @Test
    void khopThiTraThongTin() throws Exception {
        me("{\"userId\":\"" + u.userId() + "\",\"username\":\"admin01\",\"fullName\":\"Quản Trị\",\"aiAgentEnabled\":true}");
        assertThat(checker.me(u).username()).isEqualTo("admin01");
    }

    @Test
    void vaiTroLayTuAuthMeKhongTuHeaderVaMoRongAdmin() throws Exception {
        var gia = new RequestUser(u.userId(), Set.of("ADMIN"), Set.of("DOOR_CONTROL"), "Bearer t");
        me("{\"userId\":\"" + u.userId() + "\",\"roles\":[\"RESIDENT\"],\"permissions\":[]}");
        var thuc = gia.verified(checker.me(gia));
        assertThat(thuc.roles()).containsExactly("RESIDENT");
        assertThat(thuc.perms()).isEmpty();
        assertThat(thuc.bearer()).isEqualTo("Bearer t");

        me("{\"userId\":\"" + u.userId() + "\",\"roles\":[\"ADMIN\"],\"permissions\":[\"REQUEST_MANAGE\"]}");
        var admin = gia.verified(checker.me(gia));
        assertThat(admin.roles()).containsExactlyInAnyOrder("ADMIN", "MANAGER", "SECURITY");
        assertThat(admin.hasPerm("REQUEST_MANAGE")).isTrue();
    }

    @Test
    void docGhiDeHanMucTuAuthMe() throws Exception {
        me("{\"userId\":\"" + u.userId() + "\",\"aiDailyMessageLimit\":7,\"aiDailyTokenLimit\":null}");
        var info = checker.me(u);
        assertThat(info.aiDailyMessageLimit()).isEqualTo(7);
        assertThat(info.aiDailyTokenLimit()).isNull();
        me("{\"userId\":\"" + u.userId() + "\"}");
        assertThat(checker.me(u).aiDailyMessageLimit()).isNull();
    }
}
