package vn.edu.srp.identity.exception;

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
import vn.edu.srp.identity.service.AuthService;

/**
 * Moi loi tra ve theo RFC 7807 (Problem Details for HTTP APIs): kieu noi dung
 * {@code application/problem+json} voi bon truong chuan type / title / status / detail.
 *
 * <p>Truoc day dung dang tu che {@code {"error": "..."}} — doi sang chuan de client
 * (frontend, ai-service) khong phai hoc rieng mot dinh dang loi cua he thong nay.
 * Spring tu dat Content-Type khi handler tra ve {@link ProblemDetail}.
 */
// Bat buoc: bat spring.mvc.problemdetails cung dang ky ProblemDetailsExceptionHandler cua
// Spring, va no CUNG bat MethodArgumentNotValidException. Khong dat do uu tien thi handler
// cua Spring thang, client chi nhan "Invalid request content." va mat danh sach loi tung truong.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class ApiExceptionHandler {

    /** URI dinh danh loai loi. Khong can tro toi trang that; chi can on dinh va duy nhat. */
    private static final String TYPE_BASE = "https://smart-apartment-platform/errors/";

    @ExceptionHandler(ApiException.class)
    ProblemDetail handle(ApiException e) {
        ProblemDetail pd = problem(e.getStatus(), e.getMessage());
        e.getProperties().forEach(pd::setProperty);
        return pd;
    }

    /**
     * Tra ve TOAN BO loi cua tat ca cac truong, khong phai chi loi dau tien: nguoi dung
     * dien sai ba truong thi sua mot lan, khong phai submit ba lan moi biet het.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handle(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            // Mot truong co the vi pham nhieu rang buoc (vua @NotBlank vua @Size) -> gop lai.
            fieldErrors.merge(fe.getField(), fe.getDefaultMessage(), (existing, next) -> existing + "; " + next);
        }
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "du lieu gui len khong hop le");
        // Truong mo rong ngoai chuan RFC 7807 — chuan cho phep bo sung thuoc tinh rieng.
        pd.setProperty("errors", fieldErrors);
        return pd;
    }

    // Hai request dong thoi cung dang ky mot username thi kiem tra truoc trong
    // AuthService khong chan duoc; rang buoc UNIQUE cua database moi la chot chan.
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handle(DataIntegrityViolationException e) {
        return problem(HttpStatus.CONFLICT, "username hoac email da ton tai");
    }

    private static ProblemDetail problem(HttpStatusCode status, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(HttpStatus.valueOf(status.value()).getReasonPhrase());
        pd.setType(URI.create(TYPE_BASE + slug(status)));
        return pd;
    }

    /** CONFLICT -> "conflict", UNPROCESSABLE_ENTITY -> "unprocessable-entity". */
    private static String slug(HttpStatusCode status) {
        return HttpStatus.valueOf(status.value()).name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
