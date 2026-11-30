package vn.edu.srp.agent.guard;

import java.util.List;

/**
 * {@code tokens} = prompt + completion cua lan goi phan loai (0 neu khong co usage/khong goi duoc).
 * {@code nhom} = ma nhom tool bo phan loai chon (ToolGroups.Nhom); rong = nap du tool.
 */
public record Classification(boolean inScope, String category, long tokens, List<String> nhom) {

    public Classification(boolean inScope, String category, long tokens) {
        this(inScope, category, tokens, List.of());
    }
}
