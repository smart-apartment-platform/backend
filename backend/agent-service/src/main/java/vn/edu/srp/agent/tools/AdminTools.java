package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.util.Optional;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import vn.edu.srp.agent.gateway.GatewayClient;

@Component
public class AdminTools {

    private final GatewayClient gw;

    public AdminTools(GatewayClient gw) { this.gw = gw; }

    @Tool(name = "thong_ke_tai_khoan", description = "Danh sách tài khoản (tối đa 200): vai trò, đang hoạt động, đang bị tạm khóa đăng nhập, quyền bổ sung, có được dùng trợ lý AI.")
    public String thongKeTaiKhoan(ToolContext ctx) {
        return run(ctx, "thong_ke_tai_khoan", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/identity/users?size=200"));
    }

    @Tool(name = "tra_nhat_ky", description = "Tra nhật ký thao tác: ai làm gì, lúc nào. Lọc theo khoảng thời gian ISO-8601, tên đăng nhập, từ khóa hành động.")
    public String traNhatKy(@ToolParam(description = "Từ thời điểm ISO-8601 có múi giờ", required = false) String from,
                            @ToolParam(description = "Đến thời điểm ISO-8601 có múi giờ", required = false) String to,
                            @ToolParam(description = "Tên đăng nhập (chứa)", required = false) String username,
                            @ToolParam(description = "Từ khóa tìm trong hành động/đường dẫn", required = false) String q,
                            ToolContext ctx) {
        String path = UriComponentsBuilder.fromPath("/api/v1/audit")
                .queryParamIfPresent("from", Optional.ofNullable(blank(from)))
                .queryParamIfPresent("to", Optional.ofNullable(blank(to)))
                .queryParamIfPresent("username", Optional.ofNullable(blank(username)))
                .queryParamIfPresent("q", Optional.ofNullable(blank(q)))
                .queryParam("size", 50).encode().build().toUriString();
        return run(ctx, "tra_nhat_ky", path, () -> gw.get(turn(ctx).user(), path));
    }
}
