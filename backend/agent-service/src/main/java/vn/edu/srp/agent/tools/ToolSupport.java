package vn.edu.srp.agent.tools;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final ZoneId GIO_VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DINH_DANG_VN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Ca gia tri JSON la mot thoi diem ISO co mui gio (Instant cua backend), khong khop chu nam giua cau. */
    private static final Pattern THOI_DIEM = Pattern.compile(
            "\"(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?(?:Z|[+-]\\d{2}:\\d{2}))\"");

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
            String out = gioVietNam(result instanceof String s ? s : JSON.writeValueAsString(result));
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

    /**
     * Backend tra thoi diem dang ISO UTC ("2026-11-30T18:10:26Z"); LLM doc nguyen van nen bao
     * "18:10 30/11" trong khi la 01:10 01/12 gio VN. Doi moi gia tri nhu vay sang gio VN truoc khi
     * dua cho LLM. Ngay khong co gio (ngay sinh, han hoa don) giu nguyen.
     */
    static String gioVietNam(String json) {
        Matcher m = THOI_DIEM.matcher(json);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String thay;
            try {
                thay = "\"" + OffsetDateTime.parse(m.group(1)).atZoneSameInstant(GIO_VN).format(DINH_DANG_VN) + " (giờ VN)\"";
            } catch (DateTimeParseException e) {
                thay = m.group();
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(thay));
        }
        return m.appendTail(sb).toString();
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
