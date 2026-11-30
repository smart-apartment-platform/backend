package vn.edu.srp.agent.tools;

import java.util.function.Supplier;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.ToolCallLog;

/**
 * Boc moi loi goi tool: dem so lan (chan vuot gioi han), do thoi gian, ghi log cho lich su chat,
 * va doi loi gateway thanh cau tieng Viet de LLM noi lai cho nguoi dung — khong lo loi goc.
 */
public final class ToolSupport {

    public static final String CONTEXT_KEY = "turn";
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    private ToolSupport() {}

    public static TurnContext turn(ToolContext ctx) {
        return (TurnContext) ctx.getContext().get(CONTEXT_KEY);
    }

    public static String run(ToolContext ctx, String name, String args, Supplier<Object> body) {
        TurnContext turn = turn(ctx);
        if (turn.isCancelled()) {
            return loi("Lượt hỏi đã hết thời gian, không tra cứu thêm.");
        }
        if (!turn.tryCount()) {
            turn.logs().add(new ToolCallLog(name, args, "vượt giới hạn", 0, "TU_CHOI"));
            return loi("Đã vượt giới hạn số lần tra cứu trong một câu hỏi. Hãy trả lời bằng thông tin đã có.");
        }
        long t0 = System.nanoTime();
        try {
            Object result = body.get();
            String out = result instanceof String s ? s : JSON.writeValueAsString(result);
            turn.logs().add(new ToolCallLog(name, args, tomTat(out), ms(t0), "OK"));
            return out;
        } catch (GatewayCallException e) {
            String msg = e.status() == 403 ? "Bạn không có quyền xem thông tin này."
                    : e.status() == 401 ? "Phiên đăng nhập đã hết hạn."
                    : e.status() == 404 ? "Không tìm thấy dữ liệu."
                    : e.status() >= 500 ? "Hệ thống đang bận, chưa lấy được dữ liệu."
                    : e.detail() == null || e.detail().isBlank() ? "Yêu cầu chưa hợp lệ."
                    : "Yêu cầu chưa hợp lệ: " + e.detail();
            turn.logs().add(new ToolCallLog(name, args, msg, ms(t0), "LOI"));
            return loi(msg);
        } catch (AgentException e) {
            // Cau tieng Viet viet san cho nguoi dung (vd chua cau hinh embedding).
            turn.logs().add(new ToolCallLog(name, args, e.getMessage(), ms(t0), "LOI"));
            return loi(e.getMessage());
        } catch (Exception e) {
            turn.logs().add(new ToolCallLog(name, args, e.getClass().getSimpleName(), ms(t0), "LOI"));
            return loi("Không lấy được dữ liệu.");
        }
    }

    private static String loi(String msg) {
        return JSON.createObjectNode().put("loi", msg).toString();
    }

    private static String tomTat(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "…";
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
