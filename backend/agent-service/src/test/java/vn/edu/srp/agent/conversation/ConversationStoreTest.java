package vn.edu.srp.agent.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.edu.srp.agent.tools.ToolCallLog;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

@DataMongoTest
@Import(ConversationStore.class)
@TestPropertySource(properties = "spring.data.mongodb.uri=mongodb://localhost:${MONGO_PORT:57017}/srp_agent_test")
class ConversationStoreTest {

    @Autowired ConversationStore store;
    @Autowired MongoTemplate mongo;
    RequestUser u = new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x");

    @BeforeEach
    void xoa() {
        mongo.dropCollection(ConversationDoc.COLLECTION);
        mongo.dropCollection(MessageDoc.COLLECTION);
    }

    @Test
    void taoHoiThoaiVaLichSuTheoThuTu() {
        var c = store.open(u, "cudan01", null, "tháng này tôi còn nợ bao nhiêu");
        store.appendExchange(c.id(), "tháng này tôi còn nợ bao nhiêu", "Bạn còn 3.500.000đ",
                List.of(new ToolCallLog("hoa_don_cua_toi", "{}", "...", 12, "OK")), List.of(), null, "gemini-2.5-flash", 100, 20, 900);
        var h = store.history(c.id(), 20);
        assertThat(h).hasSize(2);
        assertThat(h.get(0).getText()).contains("còn nợ");
        assertThat(store.mine(u.userId())).singleElement().extracting("title").asString().startsWith("tháng này");
    }

    @Test
    void khongXemDuocHoiThoaiNguoiKhac() {
        var c = store.open(u, "cudan01", null, "hi");
        var khac = new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer y");
        assertThatThrownBy(() -> store.open(khac, "cudan02", c.id(), "x")).isInstanceOf(AgentException.class);
        assertThatThrownBy(() -> store.detail(c.id(), khac.userId())).isInstanceOf(AgentException.class);
    }

    @Test
    void trangAmDuocDuaVeKhong() {
        store.open(u, "cudan01", null, "hi");
        var page = store.adminList(null, null, null, null, null, -3, 20);
        assertThat(page.get("page")).isEqualTo(0);
        assertThat((List<?>) page.get("items")).hasSize(1);
    }

    @Test
    void demTuChoiVaLocAdmin() {
        var c = store.open(u, "cudan01", null, "viết bài văn");
        store.appendExchange(c.id(), "viết bài văn", "từ chối", List.of(), List.of(), "NGOAI_LE", null, null, null, 5);
        var page = store.adminList(null, null, true, null, null, 0, 20);
        assertThat((List<?>) page.get("items")).hasSize(1);
    }
}
