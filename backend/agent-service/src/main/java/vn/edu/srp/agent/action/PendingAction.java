package vn.edu.srp.agent.action;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Thao tac ghi agent da soan, cho nguoi dung xac nhan. method/path do CODE dung, khong lay tu LLM.
 * {@code loat} khac rong = the gom nhieu lenh goi (vd phan cong ca cho ca tuan) — khi do bo qua method/path/body.
 */
public record PendingAction(String id, UUID userId, String conversationId, String tool, String method,
                            String path, JsonNode body, String tieuDe, List<String> dongMoTa, Instant createdAt,
                            List<Goi> loat) {

    /** Mot lenh goi trong the gom; moTa dung de bao loi tung dong. */
    public record Goi(String method, String path, JsonNode body, String moTa) {}

    public PendingAction(String id, UUID userId, String conversationId, String tool, String method,
                         String path, JsonNode body, String tieuDe, List<String> dongMoTa, Instant createdAt) {
        this(id, userId, conversationId, tool, method, path, body, tieuDe, dongMoTa, createdAt, null);
    }
}
