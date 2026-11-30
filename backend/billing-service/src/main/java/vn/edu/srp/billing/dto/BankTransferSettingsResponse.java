package vn.edu.srp.billing.dto;

public record BankTransferSettingsResponse(String bankId, String bankName,
                                           String accountNumber, String accountName,
                                           boolean demo, MomoWallet momoWallet) {
    public record MomoWallet(String phone, String accountName, String qrPayload) { }
}
