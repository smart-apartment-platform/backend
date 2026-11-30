package vn.edu.srp.agent.service;

import vn.edu.srp.agent.dto.ChatReply;

/** Su kien cua mot luot chat (stream); /chat dung {@link #NONE}. */
public interface TurnListener {

    TurnListener NONE = new TurnListener() {};

    default void onStart(String conversationId) {}

    default void onTool(String name) {}

    default void onDelta(String text) {}

    default void onDone(ChatReply reply) {}

    /** Loi giua chung (LLM loi/het gio khong co cau tra loi); sau do dong stream. */
    default void onError(int status, String detail) {}
}
