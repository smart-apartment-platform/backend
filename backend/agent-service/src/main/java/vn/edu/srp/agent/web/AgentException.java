package vn.edu.srp.agent.web;

import org.springframework.http.HttpStatus;

/** Loi nghiep vu cua agent-service, tra ve ProblemDetail voi status va detail tieng Viet. */
public class AgentException extends RuntimeException {
    private final HttpStatus status;

    public AgentException(HttpStatus status, String detail) {
        super(detail);
        this.status = status;
    }

    public HttpStatus status() { return status; }
}
