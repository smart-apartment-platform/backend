package vn.edu.srp.billing.payment;

import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.assertThat;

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
}
