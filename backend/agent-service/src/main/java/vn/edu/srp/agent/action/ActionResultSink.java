package vn.edu.srp.agent.action;

import java.util.UUID;

/** Noi ghi ket qua xac nhan/huy vao lich su chat; ConversationStore (Task 9) se cai dat. */
public interface ActionResultSink {
    void append(String conversationId, UUID userId, String text);
}
