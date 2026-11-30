package vn.edu.srp.agent.controller;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.service.StatsService;

/** Thong ke tro ly AI cho ADMIN; mac dinh 7 ngay gan nhat theo gio VN, toi da 92 ngay. */
@RestController
public class StatsController {

    static final int MAX_DAYS = 92;

    private final StatsService stats;
    private final AiAccessChecker access;

    public StatsController(StatsService stats, AiAccessChecker access) {
        this.stats = stats;
        this.access = access;
    }

    @GetMapping("/admin/stats")
    Map<String, Object> get(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                            HttpServletRequest req) {
        RequestUser h = RequestUser.from(req);
        if (!h.verified(access.me(h)).hasRole("ADMIN")) throw new AgentException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên.");
        LocalDate today = LocalDate.now(StatsService.VN);
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(6);
        if (start.isAfter(end)) throw new AgentException(HttpStatus.BAD_REQUEST, "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw new AgentException(HttpStatus.BAD_REQUEST, "Khoảng thống kê tối đa " + MAX_DAYS + " ngày.");
        }
        return stats.stats(start, end);
    }
}
