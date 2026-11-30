package vn.edu.srp.agent.service;

import java.util.UUID;
import vn.edu.srp.agent.repository.ConversationStore;

/** Noi ghi ket qua xac nhan/huy vao lich su chat; ConversationStore (Task 9) se cai dat. */
public interface ActionResultSink {
    void append(String conversationId, UUID userId, String text);
}
