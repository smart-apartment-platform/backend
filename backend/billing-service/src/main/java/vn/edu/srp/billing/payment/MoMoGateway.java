package vn.edu.srp.billing.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class MoMoGateway implements PaymentGateway {

    private final MoMoProperties props;
    private final RestClient http;
    private final ObjectMapper json;

    public MoMoGateway(MoMoProperties props, RestClient http, ObjectMapper json) {
        this.props = props;
        // http co the null trong unit test chi kiem chu ky; goi mang moi can.
        this.http = http != null ? http : RestClient.create();
        this.json = json;
    }

    @Override
    public CreateResult createPayment(String orderId, long amount, String orderInfo) {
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
        body.put("lang", "vi");
        body.put("signature", kyHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/create")
                .body(body).retrieve().body(String.class);
        try {
            JsonNode n = json.readTree(resp);
            return new CreateResult(n.path("payUrl").asText(null), resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo create tra ve khong doc duoc: " + resp, e);
        }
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
        body.put("signature", kyHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/query")
                .body(body).retrieve().body(String.class);
        return docKetQua(orderId, resp);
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
        boolean verified = chuKyKhop(raw, b.get("signature"));
        int rc = docInt(b.getOrDefault("resultCode", "-1"), -1);
        long amount = docLong(b.getOrDefault("amount", "0"), 0);
        return new MoMoResult(verified, rc, b.get("transId"), amount, thanhJson(b));
    }

    /** IPN la endpoint cong khai, khong xac thuc — khong duoc de input rac lam nem loi 500;
     *  parse loi thi tra ve gia tri mac dinh, chu ky khong khop da lam verified=false roi. */
    private static int docInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long docLong(String s, long def) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private MoMoResult docKetQua(String orderId, String resp) {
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
            String chuKy = n.path("signature").asText(null);
            boolean verified = chuKy == null || chuKy.isBlank() || chuKyKhop(raw, chuKy);
            return new MoMoResult(verified, rc, transId, amount, resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo query tra ve khong doc duoc: " + resp, e);
        }
    }

    /** Cot billing.payment.raw_response la jsonb — Map.toString() cua Java KHONG phai JSON
     *  hop le va lam ca transaction chot tien bi rollback. Phai serialize dang hoang. */
    private String thanhJson(Map<String, String> b) {
        try {
            return json.writeValueAsString(b);
        } catch (Exception e) {
            throw new IllegalStateException("Khong serialize duoc IPN thanh JSON", e);
        }
    }

    /** So sanh chu ky hang thoi gian, tranh ro ri qua timing side-channel (CWE-208). */
    private boolean chuKyKhop(String rawData, String chuKyMoMo) {
        if (chuKyMoMo == null) return false;
        return java.security.MessageDigest.isEqual(
                kyHmac(rawData).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                chuKyMoMo.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** HMAC-SHA256 hex thuong. */
    public String kyHmac(String rawData) {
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
