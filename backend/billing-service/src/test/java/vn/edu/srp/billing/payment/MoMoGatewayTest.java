package vn.edu.srp.billing.payment;

import org.junit.jupiter.api.*;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class MoMoGatewayTest {

    // secretKey test cong khai cua MoMo sandbox
    MoMoProperties props = new MoMoProperties("https://test-payment.momo.vn/v2/gateway/api",
            "MOMO", "F8BBA842ECF85", "K951B6PE1waDMi640xX08PD3vg6EkVlz", "http://x/return", "http://x/ipn");
    MoMoGateway gw = new MoMoGateway(props, null, new com.fasterxml.jackson.databind.ObjectMapper());

    @Test @DisplayName("HMAC-SHA256 dung vector chuan")
    void hmac_dung() {
        // rawData don gian, chu ky doi chieu tinh san bang cong cu ngoai
        String raw = "accessKey=F8BBA842ECF85&amount=1000";
        String sig = gw.kyHmac(raw);
        // gia tri tinh truoc bang: printf '...' | openssl dgst -sha256 -hmac '<secretKey>'
        assertThat(sig).isEqualTo("a218e73338a0d786328051efec63845249304b4201956ce8d1a872f5bae27c28");
    }

    @Test @DisplayName("verifyIpn: chu ky dung thi verified=true, chu ky sai thi verified=false")
    void verifyIpn_kiem_chu_ky() {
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
        body.put("signature", gw.kyHmac(raw));

        assertThat(gw.verifyIpn(body).verified()).isTrue();

        body.put("signature", "deadbeef");
        assertThat(gw.verifyIpn(body).verified()).isFalse();
    }

    @Test @DisplayName("verifyIpn: input rac (amount/resultCode khong phai so) khong nem loi, verified=false")
    void verifyIpn_input_rac_khong_nem() {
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
}
