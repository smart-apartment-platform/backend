package vn.edu.srp.billing.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "srp.momo")
public record MoMoProperties(String endpoint, String partnerCode, String accessKey,
                             String secretKey, String redirectUrl, String ipnUrl) { }
