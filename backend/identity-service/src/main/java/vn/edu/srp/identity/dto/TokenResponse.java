package vn.edu.srp.identity.dto;

/** `expiresIn` tinh bang giay va la han cua access token. */
public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresIn) {
}
