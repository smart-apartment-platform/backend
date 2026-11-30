package vn.edu.srp.agent.dto;

import java.util.List;


/** {@code messageId} = id tin ASSISTANT vua luu (dung de danh gia cau tra loi). */
public record ChatReply(String conversationId, String messageId, String reply, List<ActionCard> cards, List<Citation> citations,
                        List<String> toolsUsed, boolean refused, QuotaUsage usage, String model) {}
