package vn.edu.srp.agent.conversation;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.tools.ToolCallLog;

@Document(MessageDoc.COLLECTION)
public record MessageDoc(@Id String id, @Indexed String conversationId, @Indexed(expireAfter = "180d") Instant at,
                         String role, String content, List<ToolCallLog> toolCalls, List<ActionCard> cards,
                         String refused, String model, Integer tokensIn, Integer tokensOut, Long latencyMs) {
    public static final String COLLECTION = "agent_message";
}
