package vn.edu.srp.billing.exception;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Moi loi tra ve theo RFC 7807, dong dang voi gateway va identity-service — client chi
 * phai xu ly mot dinh dang loi cho ca he thong.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final String TYPE_BASE = "https://smart-apartment-platform/errors/";

    @ExceptionHandler(ApiException.class)
    ProblemDetail handle(ApiException e) {
        return problem(e.getStatus(), e.getMessage());
    }

    /** Tra ve TOAN BO loi cua moi truong de nguoi dung sua mot lan, khong phai submit nhieu lan. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handle(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            fieldErrors.merge(fe.getField(), fe.getDefaultMessage(), (existing, incoming) -> existing + "; " + incoming);
        }
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "du lieu gui len khong hop le");
        pd.setProperty("errors", fieldErrors);
        return pd;
    }

    // Hai request dong thoi cung ghi trung du lieu (vd. ma hoa don) thi kiem tra truoc trong
    // service khong chan duoc; rang buoc UNIQUE cua database moi la chot chan.
    //
    // Cau nay hien ra tren duong tien: nguoi thua cuoc dua khi bam thanh toan hai lan se doc no.
    // Phai la mot cau cu dan hieu va biet lam gi tiep, khong phai thuat ngu noi bo.
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handle(DataIntegrityViolationException e) {
        return problem(HttpStatus.CONFLICT, "thao tac nay da duoc thuc hien, vui long tai lai trang de xem trang thai moi nhat");
    }

    private static ProblemDetail problem(HttpStatusCode status, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(HttpStatus.valueOf(status.value()).getReasonPhrase());
        pd.setType(URI.create(TYPE_BASE + slug(status)));
        return pd;
    }

    private static String slug(HttpStatusCode status) {
        return HttpStatus.valueOf(status.value()).name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
