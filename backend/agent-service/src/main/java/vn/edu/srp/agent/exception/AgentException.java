package vn.edu.srp.agent.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** Loi nghiep vu cua agent-service, tra ve ProblemDetail voi status va detail tieng Viet. */
public class AgentException extends RuntimeException {
    private final HttpStatus status;
    private final Map<String, String> headers;

    public AgentException(HttpStatus status, String detail) {
        this(status, detail, Map.of());
    }

    public AgentException(HttpStatus status, String detail, Map<String, String> headers) {
        super(detail);
        this.status = status;
        this.headers = headers;
    }

    public HttpStatus status() { return status; }

    /** Header tra kem (vd Retry-After). */
    public Map<String, String> headers() { return headers; }
}
