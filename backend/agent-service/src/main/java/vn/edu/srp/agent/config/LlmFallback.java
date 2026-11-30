package vn.edu.srp.agent.config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Doi model khi LLM qua tai: API mien phi hay tra 429 (het han muc theo model) / 503 (model qua tai).
 * Moi model co han muc rieng nen goi lai bang model khac thuong qua ngay.
 *
 * <p>Model vua loi bi "nghi" {@link #NGHI_MS} cho MOI nguoi dung — luot sau khoi cho loi lai. Ca chuoi deu
 * dang nghi thi van thu het (thu con hon tra loi ngay).
 */
@Component
public class LlmFallback {

    static final long NGHI_MS = 60_000;
    private static final Pattern HTTP = Pattern.compile("HTTP (\\d{3})");

    private final List<String> chuoi;
    private final Map<String, Long> nghiDen = new ConcurrentHashMap<>();
    private final LongSupplier now;

    @Autowired
    public LlmFallback(@Value("${spring.ai.openai.chat.options.model:}") String chinh,
                       @Value("${srp.agent.fallback-models:}") List<String> duPhong) {
        this(chinh, duPhong, System::currentTimeMillis);
    }

    LlmFallback(String chinh, List<String> duPhong, LongSupplier now) {
        Set<String> s = new LinkedHashSet<>();
        if (chinh != null && !chinh.isBlank()) s.add(chinh.trim());
        if (duPhong != null) duPhong.stream().filter(m -> m != null && !m.isBlank()).map(String::trim).forEach(s::add);
        this.chuoi = List.copyOf(s);
        this.now = now;
    }

    /** Model chinh (dau chuoi). */
    public String chinh() {
        return chuoi.isEmpty() ? null : chuoi.get(0);
    }

    /** Thu tu thu: {@code dau} (vd model vua chay duoc trong luot, model phan loai) truoc, roi chuoi; bo model dang nghi. */
    public List<String> thuTu(String dau) {
        Set<String> s = new LinkedHashSet<>();
        if (dau != null && !dau.isBlank()) s.add(dau);
        s.addAll(chuoi);
        long t = now.getAsLong();
        List<String> ranh = new ArrayList<>();
        for (String m : s) if (nghiDen.getOrDefault(m, 0L) <= t) ranh.add(m);
        return ranh.isEmpty() ? List.copyOf(s) : ranh;
    }

    public void loi(String model) {
        if (model != null) nghiDen.put(model, now.getAsLong() + NGHI_MS);
    }

    public void thanhCong(String model) {
        if (model != null) nghiDen.remove(model);
    }

    /**
     * Chi doi model khi loi do PHIA nha cung cap/model: 404 (model khong ton tai), 408, 429, 5xx, timeout,
     * mat ket noi. 400/401/403 (prompt sai, khoa sai) thi model nao cung loi nhu nhau → khong doi.
     */
    public static boolean nenDoiModel(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause() == c ? null : c.getCause()) {
            Integer st = c instanceof WebClientResponseException w ? Integer.valueOf(w.getStatusCode().value())
                    : c instanceof RestClientResponseException r ? Integer.valueOf(r.getStatusCode().value())
                    : maHttp(c.getMessage());
            if (st != null) return st == 404 || st == 408 || st == 429 || st >= 500;
            if (c instanceof TransientAiException || c instanceof ResourceAccessException
                    || c instanceof WebClientRequestException || c instanceof IOException || c instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }

    /** Mot dong cho log: loi 429 cua Gemini kem body JSON vai chuc dong. */
    public static String tomTat(Throwable e) {
        String m = e.getMessage() == null ? "" : e.getMessage().replaceAll("\\s+", " ");
        return e.getClass().getSimpleName() + ": " + (m.length() > 120 ? m.substring(0, 120) + "…" : m);
    }

    /** Spring AI boc loi HTTP thanh NonTransientAiException("HTTP 429 - ...") / TransientAiException. */
    private static Integer maHttp(String msg) {
        if (msg == null) return null;
        Matcher m = HTTP.matcher(msg);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }
}
