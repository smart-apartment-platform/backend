package vn.edu.srp.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cau hinh srp.agent.* — moi gioi han cua tro ly AI deu doi duoc ma khong sua code. */
@ConfigurationProperties(prefix = "srp.agent")
public record AgentProperties(
        String gatewayUrl,
        int maxMessageChars,
        int ratePer5Min,
        int ratePerDay,
        int maxToolCalls,
        int timeoutSeconds,
        int memoryTurns,
        int pendingTtlMinutes,
        int knowledgeTopK,
        double knowledgeMinScore,
        String classifierModel,
        String llmApiKey) {

    /** Chua co khoa API that thi chat tra "Tro ly AI chua duoc cau hinh" thay vi goi LLM. */
    public boolean llmConfigured() {
        return llmApiKey != null && !llmApiKey.isBlank();
    }
}
