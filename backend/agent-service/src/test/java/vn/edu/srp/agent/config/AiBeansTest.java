package vn.edu.srp.agent.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

class AiBeansTest {

    @Test
    void boPhanLoaiNhanCauTroLyVuaNoiLamNguCanh() {
        List<Prompt> nhan = new ArrayList<>();
        ChatModel fake = p -> {
            nhan.add(p);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{\"trongPhamVi\":true,\"loai\":null}"))));
        };
        var props = new AgentProperties("http://x", 1000, 5, 30, 20, 10, 5, 0.55, "m", "");
        var call = new AiBeans().llmClassifier(fake, props, new LlmFallback("m", List.of(), System::currentTimeMillis));
        call.call("Tên khách và giờ đến?", "Nguyễn Văn A, 7h tối nay");
        call.call(null, "hóa đơn tháng này");
        String coNguCanh = nhan.get(0).getUserMessage().getText();
        assertThat(coNguCanh).contains("Tên khách và giờ đến?").contains("Nguyễn Văn A, 7h tối nay");
        assertThat(nhan.get(0).getSystemMessage().getText()).contains("bổ sung thông tin cho câu trợ lý vừa hỏi");
        assertThat(nhan.get(1).getUserMessage().getText()).isEqualTo("hóa đơn tháng này");
    }

    @Test
    void nguCanhDaiBiCatGiuPhanCuoi() {
        String dai = "x".repeat(2000) + " Tên khách?";
        String t = AiBeans.userText(dai, "Minh");
        assertThat(t).contains("Tên khách?").hasSizeLessThan(AiBeans.MAX_NGU_CANH + 200);
    }

    @Test
    void boPhanLoaiQuaTaiThiDoiModel() {
        List<String> models = new ArrayList<>();
        ChatModel fake = p -> {
            String m = ((org.springframework.ai.openai.OpenAiChatOptions) p.getOptions()).getModel();
            models.add(m);
            if (m.equals("loai")) throw new org.springframework.ai.retry.NonTransientAiException("HTTP 429 - RESOURCE_EXHAUSTED");
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{\"trongPhamVi\":true}"))));
        };
        var props = new AgentProperties("http://x", 1000, 5, 30, 20, 10, 5, 0.55, "loai", "");
        var call = new AiBeans().llmClassifier(fake, props, new LlmFallback("chinh", List.of("phu"), System::currentTimeMillis));
        call.call(null, "hóa đơn tháng này");
        assertThat(models).containsExactly("loai", "chinh");
    }
}
