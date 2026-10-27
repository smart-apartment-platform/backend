package vn.edu.srp.agent.conversation;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.tools.ToolCallLog;

/**
 * {@code kind}: null = luot chat thuong; {@link #ACTION} = ket qua xac nhan/huy the; {@link #SYSTEM} = cau he
 * thong (tro ly ban, chua cau hinh) — ca cap USER/ASSISTANT cua luot do khong dua vao bo nho hoi thoai.
 */
@Document(MessageDoc.COLLECTION)
public record MessageDoc(@Id String id, @Indexed String conversationId, @Indexed(expireAfter = "180d") Instant at,
                         String role, String content, List<ToolCallLog> toolCalls, List<ActionCard> cards,
                         String refused, String model, Integer tokensIn, Integer tokensOut, Long latencyMs,
                         String kind) {
    public static final String COLLECTION = "agent_message";
    public static final String ACTION = "ACTION";
    public static final String SYSTEM = "SYSTEM";
}
