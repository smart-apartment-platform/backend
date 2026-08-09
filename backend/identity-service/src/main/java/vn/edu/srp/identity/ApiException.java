package vn.edu.srp.identity;

import org.springframework.http.HttpStatus;

/** Loi nghiep vu kem ma HTTP; ApiExceptionHandler doi thanh JSON {"error": "..."}. */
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
