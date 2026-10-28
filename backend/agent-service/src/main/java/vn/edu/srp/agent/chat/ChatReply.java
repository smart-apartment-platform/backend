package vn.edu.srp.agent.chat;

import java.util.List;

import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.guard.QuotaUsage;
import vn.edu.srp.agent.knowledge.Citation;

public record ChatReply(String conversationId, String reply, List<ActionCard> cards, List<Citation> citations,
                        List<String> toolsUsed, boolean refused, QuotaUsage usage) {}
