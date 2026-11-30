package vn.edu.srp.identity.dto;

import vn.edu.srp.identity.util.PasswordPolicy;

/**
 * Goi P1 #1. Khong dat rang buoc do dai o day: PasswordPolicy tra ve ly do cu the bang tieng
 * Viet trong {@code detail}, thay vi thong diep chung "du lieu gui len khong hop le".
 */
public record ResetPasswordRequest(String token, String newPassword) {
}
