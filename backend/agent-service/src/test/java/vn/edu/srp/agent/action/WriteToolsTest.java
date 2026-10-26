package vn.edu.srp.agent.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.tools.ToolSupport;
import vn.edu.srp.agent.tools.TurnContext;
import vn.edu.srp.agent.web.RequestUser;

class WriteToolsTest {

    PendingActionStore store = mock(PendingActionStore.class);
    WriteTools tools = new WriteTools(store);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x"), "c1", 5);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    @Test
    void soanDangKyKhachTaoTheKhongGoiApi() {
        when(store.save(any())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        String out = tools.soanDangKyKhach("Nguyễn Minh", "0901234567", "2026-10-26T19:00:00+07:00", "2026-10-26T23:00:00+07:00", null, ctx);
        verify(store).save(any());
        assertThat(turn.cards()).singleElement().extracting("tieuDe").isEqualTo("Đăng ký khách thăm");
        assertThat(out).contains("đang chờ người dùng bấm Xác nhận");
    }

    @Test
    void thieuTenKhachHoiLai() {
        String out = tools.soanDangKyKhach(" ", null, "2026-10-26T19:00:00+07:00", "2026-10-26T23:00:00+07:00", null, ctx);
        assertThat(out).contains("Thiếu");
        assertThat(turn.cards()).isEmpty();
    }
}
