package vn.edu.srp.agent.action;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/** Thao tac ghi agent da soan, cho nguoi dung xac nhan. method/path do CODE dung, khong lay tu LLM. */
public record PendingAction(String id, UUID userId, String conversationId, String tool, String method,
                            String path, JsonNode body, String tieuDe, List<String> dongMoTa, Instant createdAt) {}
