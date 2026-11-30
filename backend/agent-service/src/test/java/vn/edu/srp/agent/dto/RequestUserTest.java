package vn.edu.srp.agent.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.edu.srp.agent.exception.AgentException;

class RequestUserTest {

    @Test
    void docHeaderGateway() {
        var req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b");
        req.addHeader("X-Roles", "ADMIN, MANAGER,SECURITY");
        req.addHeader("X-Perms", "DOOR_CONTROL");
        req.addHeader("Authorization", "Bearer abc");
        RequestUser u = RequestUser.from(req);
        assertThat(u.roles()).containsExactlyInAnyOrder("ADMIN", "MANAGER", "SECURITY");
        assertThat(u.hasPerm("DOOR_CONTROL")).isTrue();
        assertThat(u.bearer()).isEqualTo("Bearer abc");
    }

    @Test
    void thieuHeaderLa401() {
        assertThatThrownBy(() -> RequestUser.from(new MockHttpServletRequest()))
                .isInstanceOf(AgentException.class)
                .extracting("status").hasToString("401 UNAUTHORIZED");
    }
}
