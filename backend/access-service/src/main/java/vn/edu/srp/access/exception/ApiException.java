package vn.edu.srp.access.exception;

import org.springframework.http.HttpStatus;

/**
 * Loi nghiep vu kem ma HTTP; ApiExceptionHandler doi thanh ProblemDetail (RFC 7807).
 *
 * <p>Trung ten voi lop cung ten ben residence-service/identity-service. KHONG dua len
 * common-lib duoc vi ApiExceptionHandler di kem can spring-boot-starter-web, ma common-lib
 * co y chi phu thuoc data-jpa + kafka — them web vao do se keo ca tang web vao moi dich vu
 * dung chung thu vien. Neu sau nay co them dich vu thu ba can, hay tach mot module
 * `common-web` rieng.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
