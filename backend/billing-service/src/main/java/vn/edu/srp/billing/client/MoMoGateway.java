package vn.edu.srp.billing.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import vn.edu.srp.billing.service.MoMoCheckoutService;
import vn.edu.srp.billing.config.MoMoProperties;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.service.PaymentService;

@Component
public class MoMoGateway implements PaymentGateway {

    /**
     * Han cua don MoMo ma TA CHU DONG bao cho MoMo, qua truong {@code orderExpireTime} cua
     * {@code /create}. Don vi truyen di la PHUT.
     *
     * <p>Truoc day cho nay la mot hang so {@code TTL_MOMO = 15 phut} trong {@code PaymentService},
     * duoc mo ta la "han MAC DINH cua MoMo". Do la mot GAN NHAM: 15 phut la han cua URL lien ket
     * vi trong tai lieu tokenization ({@code pay-with-token}), khong phai han cua don
     * {@code /create}. MoMo KHONG cong bo han mac dinh nao cho don. Nen thay vi doan, ta dat.
     *
     * <p>Truong nay nam trong body nhung NGOAI chuoi ky — chuoi ky cua {@code /create} van la
     * dung 10 truong. Da kiem chung tren sandbox that: gui trong body thi {@code resultCode 0};
     * chen them vao chuoi ky thi HTTP 400 / {@code resultCode 11007} "Chu ky khong hop le", va
     * MoMo doc nguoc lai chuoi goc no mong doi — dung 10 truong, khong co truong nay.
     *
     * <p>CANH BAO — tai lieu MoMo chi ghi {@code orderExpireTime} cho {@code requestType:
     * payWithMethod}; bang tham so cua {@code captureWallet} (cai ta dung) KHONG liet ke no. MoMo
     * nhan request va tra 0, nhung KHONG co gi trong response xac nhan gia tri da duoc ap dung:
     * hoan toan co the no bi lo di. Neu bi lo, han that cua don la mot con so ta khong biet — nen
     * dung doc gia tri nay nhu mot bao dam. No la thu tot nhat ta co: mot han ta chu dong khai bao,
     * thay cho mot con so doan bua. Xem {@link vn.edu.srp.billing.service.PaymentService#ORDER_TTL} de biet
     * bien an toan duoc dat the nao va no dua tren gi.
     *
     * <p>Doi con so nay thi PHAI xem lai {@code PaymentService.ORDER_TTL} (phai LON HON) va nguong
     * {@code interval '30 minutes'} trong {@code V6__payment_idempotency.sql} (phai lon hon
     * {@code ORDER_TTL}). Test {@code MoMoIdempotencyTest#han_don_phai_dai_hon_han_gui_momo} giu
     * quan he thu nhat.
     */
    public static final Duration MOMO_ORDER_EXPIRY = Duration.ofMinutes(20);

    private final MoMoProperties props;
    private final RestClient http;
    private final ObjectMapper json;

    public MoMoGateway(MoMoProperties props, RestClient http, ObjectMapper json) {
        this.props = props;
        // http co the null trong unit test chi kiem chu ky; goi mang moi can.
        this.http = http != null ? http : RestClient.create();
        this.json = json;
    }

    /**
     * Cho phép lớp điều phối kiểm tra cấu hình trước khi đặt hóa đơn vào PROCESSING.
     * Không được coi chuỗi rỗng là cấu hình hợp lệ: nếu đi tiếp, lần ký HMAC sẽ ném
     * lỗi kỹ thuật và để lại một payment PENDING không có payUrl.
     */
    public boolean isConfigured() {
        return hasText(props.endpoint()) && hasText(props.partnerCode())
                && hasText(props.accessKey()) && hasText(props.secretKey())
                && isHttpsUrl(props.endpoint())
                && isRedirectUrl(props.redirectUrl())
                && isHttpsUrl(props.ipnUrl());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean isHttpsUrl(String value) {
        URI uri = parseUri(value);
        return uri != null && "https".equalsIgnoreCase(uri.getScheme())
                && hasRemoteHost(uri) && uri.getUserInfo() == null;
    }

    private static boolean isRedirectUrl(String value) {
        URI uri = parseUri(value);
        if (uri == null || uri.getUserInfo() != null || !hasRemoteHost(uri)) return false;
        return "https".equalsIgnoreCase(uri.getScheme())
                || "smartres".equalsIgnoreCase(uri.getScheme());
    }

    private static URI parseUri(String value) {
        if (!hasText(value)) return null;
        try {
            return URI.create(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Không cho cấu hình mặc định localhost/relative-path bị hiểu là URL IPN hoạt động. */
    private static boolean hasRemoteHost(URI uri) {
        String host = uri.getHost();
        if (host == null || host.isBlank()) return false;
        String normalized = host.toLowerCase(Locale.ROOT);
        return !normalized.equals("localhost") && !normalized.endsWith(".localhost")
                && !normalized.endsWith(".local");
    }

    @Override
    public CreateResult createPayment(String orderId, long amount, String orderInfo) {
        if (!isConfigured()) {
            throw new IllegalStateException("MoMo chua duoc cau hinh day du");
        }
        String requestId = orderId;
        String raw = "accessKey=" + props.accessKey()
                + "&amount=" + amount
                + "&extraData="
                + "&ipnUrl=" + props.ipnUrl()
                + "&orderId=" + orderId
                + "&orderInfo=" + orderInfo
                + "&partnerCode=" + props.partnerCode()
                + "&redirectUrl=" + props.redirectUrl()
                + "&requestId=" + requestId
                + "&requestType=captureWallet";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", props.partnerCode());
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", orderId);
        body.put("orderInfo", orderInfo);
        body.put("redirectUrl", props.redirectUrl());
        body.put("ipnUrl", props.ipnUrl());
        body.put("requestType", "captureWallet");
        body.put("extraData", "");
        // CO Y dat SAU khi chuoi ky da dung xong: orderExpireTime KHONG nam trong chuoi ky cua
        // /create (xem HAN_DON_GUI_MOMO). Chen no vao chuoi ky la 11007 tren sandbox.
        body.put("orderExpireTime", MOMO_ORDER_EXPIRY.toMinutes());
        body.put("lang", "vi");
        body.put("signature", signHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/create")
                .body(body).retrieve().body(String.class);
        JsonNode n;
        try {
            n = json.readTree(resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo create tra ve khong doc duoc: " + resp, e);
        }
        // MoMo bao loi NGHIEP VU trong body voi HTTP 200: so tien duoi muc toi thieu, chu ky sai,
        // partnerCode sai... Truoc day chi doc payUrl va tra ve nguyen si, nen mot loi nhu vay di
        // tiep thanh CreateResult(null, ...) -> luu vao payment -> tra PayResponse(null) voi HTTP
        // 200 -> lop idempotency CACHE cai null do -> trinh duyet chay `location.href = null`, va
        // moi lan bam lai deu nhan lai dung cai null da cache. Duong toi day co that: reserveOrder tao
        // don theo PHAN CON NO, nen mot phan du nho sau khi da thu tay mot phan roi xuong duoi muc
        // toi thieu cua MoMo.
        //
        // Nem RuntimeException la dung khuon ma MoMoCheckoutService nhip 2 dang cho: go hoa don
        // khoi PROCESSING, log kem nguyen nhan goc, tra 502. Hang Payment PENDING CO Y o lai —
        // no la thu duy nhat khop duoc IPN neu MoMo van tao don that.
        int resultCode = n.path("resultCode").asInt(-1);
        String payUrl = n.path("payUrl").asText(null);
        if (resultCode != 0 || payUrl == null || payUrl.isBlank()) {
            throw new IllegalStateException("MoMo /create tu choi don: resultCode=" + resultCode
                    + " message=" + n.path("message").asText("") + " orderId=" + orderId
                    + " payUrl=" + payUrl);
        }
        return new CreateResult(payUrl, resp);
    }

    @Override
    public MoMoResult queryStatus(String orderId) {
        String requestId = UUID.randomUUID().toString();
        String raw = "accessKey=" + props.accessKey()
                + "&orderId=" + orderId
                + "&partnerCode=" + props.partnerCode()
                + "&requestId=" + requestId;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", props.partnerCode());
        body.put("requestId", requestId);
        body.put("orderId", orderId);
        body.put("lang", "vi");
        body.put("signature", signHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/query")
                .body(body).retrieve().body(String.class);
        return parseResult(orderId, resp);
    }

    @Override
    public MoMoResult verifyIpn(Map<String, String> b) {
        // MoMo ky IPN theo thu tu truong co dinh (tai lieu MoMo AIO v2).
        String raw = "accessKey=" + props.accessKey()
                + "&amount=" + b.get("amount")
                + "&extraData=" + b.getOrDefault("extraData", "")
                + "&message=" + b.getOrDefault("message", "")
                + "&orderId=" + b.get("orderId")
                + "&orderInfo=" + b.getOrDefault("orderInfo", "")
                + "&orderType=" + b.getOrDefault("orderType", "")
                + "&partnerCode=" + b.get("partnerCode")
                + "&payType=" + b.getOrDefault("payType", "")
                + "&requestId=" + b.get("requestId")
                + "&responseTime=" + b.getOrDefault("responseTime", "")
                + "&resultCode=" + b.get("resultCode")
                + "&transId=" + b.get("transId");
        boolean verified = signatureMatches(raw, b.get("signature"));
        int rc = parseInt(b.getOrDefault("resultCode", "-1"), -1);
        long amount = parseLong(b.getOrDefault("amount", "0"), 0);
        return new MoMoResult(verified, rc, b.get("transId"), amount, toJson(b));
    }

    /** IPN la endpoint cong khai, khong xac thuc — khong duoc de input rac lam nem loi 500;
     *  parse loi thi tra ve gia tri mac dinh, chu ky khong khop da lam verified=false roi. */
    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long parseLong(String s, long def) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private MoMoResult parseResult(String orderId, String resp) {
        try {
            JsonNode n = json.readTree(resp);
            int rc = n.path("resultCode").asInt(-1);
            long amount = n.path("amount").asLong(0);
            String transId = n.path("transId").asText(null);
            // Query-response cung mang signature; verify de chac phan hoi that tu MoMo.
            String raw = "accessKey=" + props.accessKey()
                    + "&amount=" + amount
                    + "&extraData=" + n.path("extraData").asText("")
                    + "&message=" + n.path("message").asText("")
                    + "&orderId=" + orderId
                    + "&orderInfo=" + n.path("orderInfo").asText("")
                    + "&orderType=" + n.path("orderType").asText("")
                    + "&partnerCode=" + props.partnerCode()
                    + "&payType=" + n.path("payType").asText("")
                    + "&requestId=" + n.path("requestId").asText("")
                    + "&responseTime=" + n.path("responseTime").asText("")
                    + "&resultCode=" + rc
                    + "&transId=" + transId;
            // MoMo chi ky IPN, KHONG ky phan hoi /query (kiem chung tren sandbox: phan hoi
            // khong co truong "signature"). Huong nay la request do ta chu dong goi qua HTTPS
            // toi endpoint MoMo nen TLS da xac thuc may chu; van verify neu MoMo co gui chu ky.
            String signature = n.path("signature").asText(null);
            boolean verified = signature == null || signature.isBlank() || signatureMatches(raw, signature);
            return new MoMoResult(verified, rc, transId, amount, resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo query tra ve khong doc duoc: " + resp, e);
        }
    }

    /** Cot billing.payment.raw_response la jsonb — Map.toString() cua Java KHONG phai JSON
     *  hop le va lam ca transaction chot tien bi rollback. Phai serialize dang hoang. */
    private String toJson(Map<String, String> b) {
        try {
            return json.writeValueAsString(b);
        } catch (Exception e) {
            throw new IllegalStateException("Khong serialize duoc IPN thanh JSON", e);
        }
    }

    /** So sanh chu ky hang thoi gian, tranh ro ri qua timing side-channel (CWE-208). */
    private boolean signatureMatches(String rawData, String momoSignature) {
        if (momoSignature == null) return false;
        return java.security.MessageDigest.isEqual(
                signHmac(rawData).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                momoSignature.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** HMAC-SHA256 hex thuong. */
    public String signHmac(String rawData) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.secretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] h = mac.doFinal(rawData.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Ky HMAC that bai", e);
        }
    }
}
