package vn.edu.srp.billing.client;

import org.junit.jupiter.api.*;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.billing.config.MoMoProperties;
import vn.edu.srp.billing.dto.PayResponse;

class MoMoGatewayTest {

    // secretKey test cong khai cua MoMo sandbox
    MoMoProperties props = new MoMoProperties("https://test-payment.momo.vn/v2/gateway/api",
            "MOMO", "F8BBA842ECF85", "K951B6PE1waDMi640xX08PD3vg6EkVlz",
            "https://example.test/return", "https://example.test/ipn");
    MoMoGateway gw = new MoMoGateway(props, null, new com.fasterxml.jackson.databind.ObjectMapper());

    @Test @DisplayName("HMAC-SHA256 dung vector chuan")
    void hmac_matchesKnownVector() {
        // rawData don gian, chu ky doi chieu tinh san bang cong cu ngoai
        String raw = "accessKey=F8BBA842ECF85&amount=1000";
        String sig = gw.signHmac(raw);
        // gia tri tinh truoc bang: printf '...' | openssl dgst -sha256 -hmac '<secretKey>'
        assertThat(sig).isEqualTo("a218e73338a0d786328051efec63845249304b4201956ce8d1a872f5bae27c28");
    }

    @Test @DisplayName("verifyIpn: chu ky dung thi verified=true, chu ky sai thi verified=false")
    void verifyIpn_checksSignature() {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("partnerCode", "MOMO");
        body.put("orderId", "DH001");
        body.put("requestId", "DH001");
        body.put("amount", "1000");
        body.put("resultCode", "0");
        body.put("transId", "999");
        body.put("extraData", "");
        body.put("message", "");
        body.put("orderInfo", "");
        body.put("orderType", "");
        body.put("payType", "");
        body.put("responseTime", "");

        String raw = "accessKey=" + props.accessKey()
                + "&amount=" + body.get("amount")
                + "&extraData=" + body.get("extraData")
                + "&message=" + body.get("message")
                + "&orderId=" + body.get("orderId")
                + "&orderInfo=" + body.get("orderInfo")
                + "&orderType=" + body.get("orderType")
                + "&partnerCode=" + body.get("partnerCode")
                + "&payType=" + body.get("payType")
                + "&requestId=" + body.get("requestId")
                + "&responseTime=" + body.get("responseTime")
                + "&resultCode=" + body.get("resultCode")
                + "&transId=" + body.get("transId");
        body.put("signature", gw.signHmac(raw));

        assertThat(gw.verifyIpn(body).verified()).isTrue();

        body.put("signature", "deadbeef");
        assertThat(gw.verifyIpn(body).verified()).isFalse();
    }

    @Test @DisplayName("verifyIpn: input rac (amount/resultCode khong phai so) khong nem loi, verified=false")
    void verifyIpn_garbageInput_doesNotThrow() {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("partnerCode", "MOMO");
        body.put("orderId", "DH001");
        body.put("requestId", "DH001");
        body.put("amount", "abc");
        body.put("resultCode", "x");
        body.put("transId", "999");
        body.put("extraData", "");
        body.put("message", "");
        body.put("orderInfo", "");
        body.put("orderType", "");
        body.put("payType", "");
        body.put("responseTime", "");
        body.put("signature", "deadbeef");

        assertThatCode(() -> gw.verifyIpn(body)).doesNotThrowAnyException();
        assertThat(gw.verifyIpn(body).verified()).isFalse();
    }

    // ---- Bug 1: MoMo KHONG ky phan hoi cua /query (quan sat that tren sandbox) ----

    /** Dung RestClient that, chan o interceptor de tra ve mot phan hoi co san. */
    private MoMoGateway gatewayReturning(String body) {
        var http = org.springframework.web.client.RestClient.builder()
                .requestInterceptor((req, reqBody, exec) ->
                        new org.springframework.mock.http.client.MockClientHttpResponse(
                                body.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                                org.springframework.http.HttpStatus.OK))
                .build();
        return new MoMoGateway(props, http, new com.fasterxml.jackson.databind.ObjectMapper());
    }

    @Test @DisplayName("queryStatus: phan hoi khong co signature van verified=true (MoMo khong ky /query)")
    void queryStatus_noSignature_stillVerified() {
        String resp = """
                {"partnerCode":"MOMO","orderId":"DH001","requestId":"R1","extraData":"",
                 "amount":3600000,"transId":0,"payType":"","resultCode":1000,
                 "message":"Giao dich da duoc khoi tao","responseTime":1788583751895}""";

        var r = gatewayReturning(resp).queryStatus("DH001");

        assertThat(r.verified()).isTrue();
        assertThat(r.resultCode()).isEqualTo(1000);
        assertThat(r.amount()).isEqualTo(3600000);
    }

    @Test @DisplayName("queryStatus: neu MoMo CO gui signature ma sai thi verified=false")
    void queryStatus_wrongSignature_notVerified() {
        String resp = """
                {"partnerCode":"MOMO","orderId":"DH001","requestId":"R1","extraData":"",
                 "amount":3600000,"transId":0,"payType":"","resultCode":0,
                 "message":"","orderInfo":"","orderType":"","responseTime":"",
                 "signature":"deadbeef"}""";

        assertThat(gatewayReturning(resp).queryStatus("DH001").verified()).isFalse();
    }

    // ---- Bug 2: rawResponse phai la JSON hop le (cot billing.payment.raw_response la jsonb) ----

    @Test @DisplayName("verifyIpn: rawResponse la JSON hop le, khong phai Map.toString()")
    void verifyIpn_rawResponseIsJson() throws Exception {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("partnerCode", "MOMO");
        body.put("orderId", "DH001");
        body.put("requestId", "DH001");
        body.put("amount", "1000");
        body.put("resultCode", "0");
        body.put("transId", "999");
        body.put("signature", "deadbeef");

        String raw = gw.verifyIpn(body).rawResponse();

        var n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw);
        assertThat(n.path("orderId").asText()).isEqualTo("DH001");
        assertThat(n.path("transId").asText()).isEqualTo("999");
    }

    // ---- orderExpireTime: trong BODY nhung NGOAI chu ky ----

    /** Nhu gatewayTraVe nhung giu lai body da gui di de kiem chung. */
    private MoMoGateway gatewayCapturingBody(java.util.concurrent.atomic.AtomicReference<String> captured) {
        var http = org.springframework.web.client.RestClient.builder()
                .requestInterceptor((req, reqBody, exec) -> {
                    captured.set(new String(reqBody, java.nio.charset.StandardCharsets.UTF_8));
                    return new org.springframework.mock.http.client.MockClientHttpResponse(
                            "{\"resultCode\":0,\"payUrl\":\"https://momo.vn/pay/x\"}"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            org.springframework.http.HttpStatus.OK);
                })
                .build();
        return new MoMoGateway(props, http, new com.fasterxml.jackson.databind.ObjectMapper());
    }

    /**
     * Han cua don phai do TA dat, khong duoc de mac dinh: MoMo KHONG cong bo han mac dinh nao cho
     * don {@code /create} (con so 15 phut tung duoc ghim trong code la han URL lien ket vi trong
     * tai lieu tokenization, gan nham). Khong gui {@code orderExpireTime} thi bien an toan
     * {@code ORDER_TTL > han cua MoMo} khong dua tren gi ca.
     *
     * <p>Va no phai nam NGOAI chuoi ky. Kiem chung tren sandbox that (3 lenh /create, cung mot bo
     * creds, khac orderId):
     * <ul>
     *   <li>khong gui truong nay -> resultCode 0;</li>
     *   <li>gui trong body, ngoai chu ky -> resultCode 0 (chinh la cach lam o day);</li>
     *   <li>gui trong body VA trong chu ky -> HTTP 400, resultCode 11007 "Chu ky khong hop le",
     *       va MoMo doc nguoc lai chuoi goc no MONG DOI: dung 10 truong, KHONG co orderExpireTime.</li>
     * </ul>
     */
    @Test @DisplayName("createPayment: gui orderExpireTime trong body nhung KHONG dua vao chuoi ky")
    void createPayment_sendsOrderExpireTimeOutsideSignature() throws Exception {
        var captured = new java.util.concurrent.atomic.AtomicReference<String>();

        gatewayCapturingBody(captured).createPayment("DH001", 50_000, "Thanh toan DH001");

        var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(captured.get());
        assertThat(body.path("orderExpireTime").asLong())
                .as("don vi cua orderExpireTime la PHUT")
                .isEqualTo(MoMoGateway.MOMO_ORDER_EXPIRY.toMinutes());

        // Chu ky phai van la chu ky cua DUNG 10 truong. Viet lai chuoi o day (khong goi lai code
        // san xuat) de test that su rang buoc danh sach truong, chu khong chi lap lai no.
        String raw = "accessKey=" + props.accessKey()
                + "&amount=50000"
                + "&extraData="
                + "&ipnUrl=" + props.ipnUrl()
                + "&orderId=DH001"
                + "&orderInfo=Thanh toan DH001"
                + "&partnerCode=" + props.partnerCode()
                + "&redirectUrl=" + props.redirectUrl()
                + "&requestId=DH001"
                + "&requestType=captureWallet";
        assertThat(body.path("signature").asText())
                .as("them orderExpireTime vao chuoi ky lam MoMo tra 11007 — sandbox da xac nhan")
                .isEqualTo(gw.signHmac(raw));
    }

    // ------------------------------------------------------- I7 (vong cuoi): resultCode cua /create

    /**
     * MoMo bao loi NGHIEP VU trong body voi HTTP 200. Truoc day {@code createPayment} chi doc
     * payUrl va tra ve nguyen si, nen mot loi nhu vay di tiep thanh {@code CreateResult(null, ...)}
     * — duoc luu vao payment, tra ve {@code PayResponse(null)} kem HTTP 200, roi lop idempotency
     * CACHE cai null do. Trinh duyet sau do chay {@code location.href = null}, va moi lan bam lai
     * deu nhan lai dung cai null da cache.
     *
     * <p>Duong toi day co that: {@code reserveOrder} tao don theo PHAN CON NO, nen mot phan du nho sau
     * khi da thu tay mot phan roi xuong duoi muc toi thieu cua MoMo.
     */
    @Test @DisplayName("I7: /create tra resultCode != 0 (HTTP 200) -> nem, khong tra CreateResult(null)")
    void create_nonZeroResultCode_throws() {
        var gw = gatewayReturning("{\"resultCode\":11,\"message\":\"So tien khong hop le\"}");

        assertThatThrownBy(() -> gw.createPayment("DH-LOI", 500, "Thanh toan DH-LOI"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resultCode=11")
                .as("thieu nguyen nhan goc thi timeout, chu ky sai va payUrl null deu ra cung mot "
                        + "dong 502, khong doi soat duoc")
                .hasMessageContaining("So tien khong hop le");
    }

    @Test @DisplayName("I7: /create bao resultCode 0 nhung thieu payUrl -> van nem")
    void create_missingPayUrl_throws() {
        var gw = gatewayReturning("{\"resultCode\":0}");

        assertThatThrownBy(() -> gw.createPayment("DH-RONG", 50_000, "Thanh toan DH-RONG"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test @DisplayName("I7: /create thanh cong van tra payUrl nhu cu")
    void create_success_stillWorks() {
        var gw = gatewayReturning("{\"resultCode\":0,\"payUrl\":\"https://momo.vn/pay/ok\"}");

        assertThat(gw.createPayment("DH-OK", 50_000, "Thanh toan DH-OK").payUrl())
                .isEqualTo("https://momo.vn/pay/ok");
    }
}
