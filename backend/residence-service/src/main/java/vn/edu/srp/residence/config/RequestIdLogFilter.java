package vn.edu.srp.residence.config;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Dua ma request do gateway sinh ra vao MDC de moi dong log cua dich vu nay deu mang no.
 *
 * <p>Nho vay mot su co co the lan nguoc: log cua gateway va log cua tung dich vu ghep lai
 * duoc theo cung mot ma. Mau log cau hinh o application.yml (logging.pattern.level).
 *
 * <p>Phai XOA trong finally: luong duoc dung lai cho request khac, khong xoa thi request
 * sau se mang ma cua request truoc — sai lech con te hon khong co ma.
 */
@Component
public class RequestIdLogFilter extends OncePerRequestFilter {

    private static final String HEADER = "X-Request-Id";
    private static final String MDC_KEY = "requestId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String requestId = request.getHeader(HEADER);
        MDC.put(MDC_KEY, requestId == null || requestId.isBlank() ? "-" : requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
