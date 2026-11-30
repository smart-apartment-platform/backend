package vn.edu.srp.billing.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferChannel;

class BankTransferPropertiesTest {
    @Test
    void settingsBindFromTheApplicationConfigurationPrefix() {
        var environment = new MockEnvironment()
                .withProperty("srp.bank-transfer.bank-id", "970415")
                .withProperty("srp.bank-transfer.bank-name", "MB Bank DEMO")
                .withProperty("srp.bank-transfer.account-number", "000000000000")
                .withProperty("srp.bank-transfer.account-name", "DEMO KHONG CHUYEN TIEN")
                .withProperty("srp.bank-transfer.demo", "true");
        String prefix = BankTransferProperties.class.getAnnotation(ConfigurationProperties.class).prefix();

        var properties = Binder.get(environment)
                .bind(prefix, Bindable.of(BankTransferProperties.class))
                .orElseThrow(IllegalStateException::new);

        assertThat(properties.response().demo()).isTrue();
        assertThat(properties.response().accountNumber()).isEqualTo("000000000000");
    }

    @Test
    void validSettingsAreReturnedForTheResidentQr() {
        BankTransferProperties properties = new BankTransferProperties();
        properties.setBankId("970415");
        properties.setBankName("MB Bank");
        properties.setAccountNumber("123456789012");
        properties.setAccountName("DEMO APARTMENT ACCOUNT");
        properties.setDemo(true);

        var result = properties.response();

        assertThat(result.bankId()).isEqualTo("970415");
        assertThat(result.bankName()).isEqualTo("MB Bank");
        assertThat(result.accountNumber()).isEqualTo("123456789012");
        assertThat(result.accountName()).isEqualTo("DEMO APARTMENT ACCOUNT");
        assertThat(result.demo()).isTrue();
        assertThat(result.momoWallet()).isNull();
    }

    @Test
    void walletRequiresAConfiguredReceivingQr() {
        BankTransferProperties properties = new BankTransferProperties();
        properties.setMomoPhone("0900000000");
        properties.setMomoAccountName("EXAMPLE WALLET");

        assertThatThrownBy(() -> properties.requireAvailable(BankTransferChannel.MOMO_WALLET))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("QR nhận tiền MoMo chưa được cấu hình");
        properties.setMomoQrPayload("non-payment-test-payload");
        properties.requireAvailable(BankTransferChannel.MOMO_WALLET);
    }

    @Test
    void incompleteSettingsAreNotExposedAsAUsablePaymentDestination() {
        BankTransferProperties properties = new BankTransferProperties();
        properties.setAccountNumber("123456789012");

        assertThatThrownBy(properties::response)
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("chưa được cấu hình đầy đủ");
    }
}
