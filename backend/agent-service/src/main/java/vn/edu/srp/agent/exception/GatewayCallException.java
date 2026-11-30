package vn.edu.srp.agent.exception;

/** Gateway/dich vu tra 4xx/5xx. {@code detail} la cau ProblemDetail (neu co), co the null. */
public class GatewayCallException extends RuntimeException {
    private final int status;
    private final String detail;

    public GatewayCallException(int status, String detail) {
        super(status + " " + detail);
        this.status = status;
        this.detail = detail;
    }

    public int status() { return status; }

    public String detail() { return detail; }
}
