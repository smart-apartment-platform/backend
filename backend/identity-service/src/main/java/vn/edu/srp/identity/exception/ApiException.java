package vn.edu.srp.identity.exception;

import org.springframework.http.HttpStatus;

/** Loi nghiep vu kem ma HTTP; ApiExceptionHandler doi thanh RFC 7807 ProblemDetail (application/problem+json). */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final java.util.Map<String, Object> properties = new java.util.LinkedHashMap<>();

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }

    /** Thêm property mở rộng vào ProblemDetail cho các lỗi nghiệp vụ cần dữ liệu bổ sung. */
    public ApiException with(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    public java.util.Map<String, Object> getProperties() {
        return java.util.Collections.unmodifiableMap(properties);
    }
}
