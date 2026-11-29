package vn.edu.srp.billing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.billing.dto.BankTransferSettingsResponse;

@Component
@ConfigurationProperties(prefix = "srp.bank-transfer")
public class BankTransferProperties {
    private String bankId = "";
    private String bankName = "";
    private String accountNumber = "";
    private String accountName = "";
    private boolean demo;

    public String getBankId() { return bankId; }
    public void setBankId(String bankId) { this.bankId = bankId == null ? "" : bankId.trim(); }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName == null ? "" : bankName.trim(); }
    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber == null ? "" : accountNumber.trim(); }
    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName == null ? "" : accountName.trim(); }
    public boolean isDemo() { return demo; }
    public void setDemo(boolean demo) { this.demo = demo; }

    public BankTransferSettingsResponse response() {
        boolean valid = bankId.matches("\\d{6}")
                && bankName.length() >= 2 && bankName.length() <= 80
                && accountNumber.matches("\\d{6,19}")
                && accountName.length() >= 2 && accountName.length() <= 80;
        if (!valid) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Thông tin tài khoản nhận chuyển khoản chưa được cấu hình đầy đủ.");
        }
        return new BankTransferSettingsResponse(bankId, bankName, accountNumber, accountName, demo);
    }
}
