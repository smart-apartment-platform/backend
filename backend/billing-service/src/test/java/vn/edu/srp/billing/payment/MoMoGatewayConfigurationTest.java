package vn.edu.srp.billing.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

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
}
