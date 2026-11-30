package vn.edu.srp.access.exception;

import org.springframework.http.HttpStatus;

public class AccessApiException extends RuntimeException {
    private final HttpStatus status;

    public AccessApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() { return status; }
}
