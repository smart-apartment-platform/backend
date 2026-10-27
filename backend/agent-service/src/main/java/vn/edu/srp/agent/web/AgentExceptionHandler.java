package vn.edu.srp.agent.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import vn.edu.srp.agent.gateway.GatewayCallException;

@RestControllerAdvice
public class AgentExceptionHandler {

    @ExceptionHandler(AgentException.class)
    ResponseEntity<ProblemDetail> agent(AgentException e) {
        var b = ResponseEntity.status(e.status());
        e.headers().forEach(b::header);
        return b.body(ProblemDetail.forStatusAndDetail(e.status(), e.getMessage()));
    }

    /** Multipart vuot spring.servlet.multipart.max-file-size bi nem truoc controller; tra 400 kem ly do. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail fileQuaLon(MaxUploadSizeExceededException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "File tối đa 1 MB.");
    }

    /** Loi tu gateway/dich vu khac: 401 giu nguyen de FE lam moi phien; 403 giu detail; con lai 503. */
    @ExceptionHandler(GatewayCallException.class)
    ProblemDetail gateway(GatewayCallException e) {
        if (e.status() == 401) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
        }
        if (e.status() == 403) {
            String d = e.detail() == null || e.detail().isBlank() ? "Bạn không có quyền thực hiện việc này." : e.detail();
            return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, d);
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Hệ thống đang bận, thử lại sau.");
    }
}
