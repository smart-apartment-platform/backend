package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ToolLabelsTest {

    @Test
    void moiToolCoNhanRiengKhongPhaiMacDinh() {
        assertThat(ToolCatalog.RULES.map().keySet()).hasSize(132)
                .allSatisfy(n -> assertThat(ToolLabels.of(n)).isNotBlank().isNotEqualTo(ToolLabels.GENERIC));
    }

    @Test
    void toolLaDungNhanMacDinh() {
        assertThat(ToolLabels.of("khong_co")).isEqualTo(ToolLabels.GENERIC);
        assertThat(ToolLabels.of(null)).isEqualTo(ToolLabels.GENERIC);
    }
}
