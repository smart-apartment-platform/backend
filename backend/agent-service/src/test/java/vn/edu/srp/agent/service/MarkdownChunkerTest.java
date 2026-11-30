package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.dto.Chunk;

class MarkdownChunkerTest {

    @Test
    void catTheoTieuDeVaGiuDuongDan() {
        String md = """
                # Nội quy
                Chung.
                ## Tiện ích
                ### Hồ bơi
                Mở 6:00–21:00.
                ### Phòng gym
                Mở 5:30–22:00.
                """;
        var chunks = MarkdownChunker.chunk(md);
        assertThat(chunks).extracting(Chunk::headingPath)
                .contains("Nội quy", "Nội quy › Tiện ích › Hồ bơi", "Nội quy › Tiện ích › Phòng gym");
        assertThat(chunks).filteredOn(c -> c.headingPath().endsWith("Hồ bơi")).singleElement()
                .extracting(Chunk::content).asString().contains("6:00–21:00");
    }

    @Test
    void doanDaiCatTiepCoChongLap() {
        String md = "# A\n" + "x".repeat(8000);
        var chunks = MarkdownChunker.chunk(md);
        assertThat(chunks.size()).isGreaterThanOrEqualTo(3);
        assertThat(chunks).allSatisfy(c -> assertThat(c.content().length()).isLessThanOrEqualTo(3200));
    }

    @Test
    void dongThangTrongKhoiCodeKhongPhaiTieuDe() {
        String md = "# Hướng dẫn\n## Wifi\n```sh\n# reset modem\nreboot\n```\nGọi BQL nếu lỗi.\n";
        var chunks = MarkdownChunker.chunk(md);
        assertThat(chunks).singleElement().satisfies(c -> {
            assertThat(c.headingPath()).isEqualTo("Hướng dẫn › Wifi");
            assertThat(c.content()).contains("# reset modem").contains("Gọi BQL nếu lỗi.");
        });
    }

    @Test
    void boBomDauFile() {
        var chunks = MarkdownChunker.chunk("\uFEFF# Nội quy\n## Hồ bơi\nMở 6:00.\n");
        assertThat(chunks).singleElement().extracting(Chunk::headingPath).isEqualTo("Nội quy › Hồ bơi");
    }

    @Test
    void boQuaMucRong() {
        assertThat(MarkdownChunker.chunk("# A\n\n## B\n")).isEmpty();
    }
}
