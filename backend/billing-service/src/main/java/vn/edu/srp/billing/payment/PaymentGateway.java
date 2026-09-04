package vn.edu.srp.billing.payment;

import java.util.Map;

public interface PaymentGateway {
    CreateResult createPayment(String orderId, long amount, String orderInfo);
    MoMoResult queryStatus(String orderId);
    MoMoResult verifyIpn(Map<String, String> body);

    record CreateResult(String payUrl, String rawResponse) { }
    record MoMoResult(boolean verified, int resultCode, String transId, long amount, String rawResponse) { }
}
