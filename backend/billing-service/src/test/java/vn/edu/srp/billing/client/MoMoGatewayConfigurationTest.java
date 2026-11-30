package vn.edu.srp.billing.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.billing.config.MoMoProperties;

class MoMoGatewayConfigurationTest {

    private static final String ENDPOINT = "https://test-payment.momo.vn/v2/gateway/api";
    private static final String REDIRECT = "smartres://billing/return";
    private static final String IPN = "https://example.test/momo/ipn";

    @Test
    void blankCredentialsAreNotConfigured() {
        var props = new MoMoProperties(ENDPOINT, "", "", "", REDIRECT, IPN);

        assertThat(new MoMoGateway(props, RestClient.create(), new ObjectMapper()).isConfigured())
                .isFalse();
    }

    @Test
    void completeCredentialsAreConfigured() {
        var props = new MoMoProperties(ENDPOINT, "partner", "access", "secret", REDIRECT, IPN);

        assertThat(new MoMoGateway(props, RestClient.create(), new ObjectMapper()).isConfigured())
                .isTrue();
    }

    @Test
    void localOrRelativeCallbackUrlsAreNotConfigured() {
        var localRedirect = new MoMoProperties(ENDPOINT, "partner", "access", "secret",
                "http://localhost:5173/billing/return", IPN);
        var localIpn = new MoMoProperties(ENDPOINT, "partner", "access", "secret",
                REDIRECT, "http://localhost:8080/api/v1/billing/payments/momo/ipn");
        var relativeIpn = new MoMoProperties(ENDPOINT, "partner", "access", "secret",
                REDIRECT, "/api/v1/billing/payments/momo/ipn");
        var insecureEndpoint = new MoMoProperties("http://test-payment.momo.vn/v2/gateway/api",
                "partner", "access", "secret", REDIRECT, IPN);

        assertThat(configured(localRedirect)).isFalse();
        assertThat(configured(localIpn)).isFalse();
        assertThat(configured(relativeIpn)).isFalse();
        assertThat(configured(insecureEndpoint)).isFalse();
    }

    private static boolean configured(MoMoProperties properties) {
        return new MoMoGateway(properties, RestClient.create(), new ObjectMapper()).isConfigured();
    }
}
