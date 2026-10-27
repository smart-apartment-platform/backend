package vn.edu.srp.agent.conversation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(ConversationDoc.COLLECTION)
public record ConversationDoc(@Id String id, @Indexed UUID userId, String username, List<String> roles, String title,
                              Instant createdAt, @Indexed(expireAfter = "180d") Instant updatedAt,
                              int messageCount, int refusedCount) {
    public static final String COLLECTION = "agent_conversation";
}
