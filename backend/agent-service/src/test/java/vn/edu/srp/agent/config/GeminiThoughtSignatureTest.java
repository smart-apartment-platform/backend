package vn.edu.srp.agent.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GeminiThoughtSignatureTest {

    private final ObjectMapper json = new ObjectMapper();
    private final GeminiThoughtSignature g = new GeminiThoughtSignature(json);

    @Test
    void ganChuKyGiaChoToolCallThieuChuKy() throws Exception {
        String body = """
                {"model":"gemini-3-flash-preview","messages":[
                  {"role":"user","content":"Tôi còn nợ bao nhiêu?"},
                  {"role":"assistant","tool_calls":[{"id":"a","type":"function","function":{"name":"hoa_don_cua_toi","arguments":"{}"}},
                                                   {"id":"b","type":"function","function":{"name":"x","arguments":"{}"},
                                                    "extra_content":{"google":{"thought_signature":"that"}}}]},
                  {"role":"tool","tool_call_id":"a","content":"[]"}]}
                """;
        JsonNode out = json.readTree(g.ganChuKy(body.getBytes(StandardCharsets.UTF_8)));
        JsonNode calls = out.at("/messages/1/tool_calls");
        assertThat(calls.get(0).at("/extra_content/google/thought_signature").asText())
                .isEqualTo(GeminiThoughtSignature.CHU_KY_GIA);
        assertThat(calls.get(1).at("/extra_content/google/thought_signature").asText()).isEqualTo("that");
        assertThat(out.at("/messages/0/content").asText()).isEqualTo("Tôi còn nợ bao nhiêu?");
    }

    @Test
    void khongCoToolCallThiGiuNguyenBody() {
        byte[] body = "{\"messages\":[{\"role\":\"user\",\"content\":\"chào\"}]}".getBytes(StandardCharsets.UTF_8);
        assertThat(g.ganChuKy(body)).isSameAs(body);
        byte[] khongPhaiJson = "abc".getBytes(StandardCharsets.UTF_8);
        assertThat(g.ganChuKy(khongPhaiJson)).isSameAs(khongPhaiJson);
    }

    @Test
    void chiApDungChoChatCompletionsCuaGemini() {
        assertThat(GeminiThoughtSignature.apDung(
                URI.create("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"))).isTrue();
        assertThat(GeminiThoughtSignature.apDung(
                URI.create("https://generativelanguage.googleapis.com/v1beta/openai/embeddings"))).isFalse();
        assertThat(GeminiThoughtSignature.apDung(URI.create("https://api.x.ai/v1/chat/completions"))).isFalse();
        assertThat(GeminiThoughtSignature.apDung(URI.create("http://localhost:8080/api/v1/billing/invoices"))).isFalse();
    }
}
