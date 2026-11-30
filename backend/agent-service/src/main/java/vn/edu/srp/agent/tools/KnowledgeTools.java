package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.dto.Citation;
import vn.edu.srp.agent.service.KnowledgeService;

@Component
public class KnowledgeTools {

    private final KnowledgeService knowledge;

    public KnowledgeTools(KnowledgeService knowledge) { this.knowledge = knowledge; }

    @Tool(name = "tra_noi_quy", description = "Tìm trong nội quy/sổ tay cư dân do ban quản lý nạp (giờ tiện ích, quy định, phí, thủ tục). Trả các đoạn kèm đường dẫn mục để trích dẫn. Rỗng = nội quy không đề cập.")
    public String traNoiQuy(@ToolParam(description = "Câu hỏi cần tra") String cauHoi, ToolContext ctx) {
        return run(ctx, "tra_noi_quy", cauHoi, () -> {
            var hits = knowledge.search(cauHoi);
            hits.forEach(h -> turn(ctx).citations().add(new Citation(h.headingPath(), h.score())));
            return hits;
        });
    }
}
