package vn.edu.srp.agent.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * `cp .env.example .env` de khoa RONG: bien moi truong ton tai voi gia tri "" nen mac dinh sau ':' trong
 * application.yml khong duoc dung, va Spring AI tu choi khoi dong ("OpenAI API key must be set").
 * O day thay khoa rong cua Spring AI bang gia tri giu cho de dich vu van len; srp.agent.llm-api-key va
 * AGENT_EMBEDDING_API_KEY giu nguyen rong nen chat/kho tri thuc van bao "chua cau hinh".
 */
public class BlankAiKeyPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String GIU_CHO = "chua-cau-hinh";
    static final List<String> KHOA = List.of("spring.ai.openai.api-key", "spring.ai.openai.chat.api-key",
            "spring.ai.openai.embedding.api-key");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        Map<String, Object> thay = new LinkedHashMap<>();
        for (String k : KHOA) {
            if (env.containsProperty(k) && isBlank(env.getProperty(k))) thay.put(k, GIU_CHO);
        }
        if (!thay.isEmpty()) env.getPropertySources().addFirst(new MapPropertySource("agentBlankAiKeys", thay));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }
}
