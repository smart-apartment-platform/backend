package vn.edu.srp.identity;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Moi loi tra ve cung mot dang JSON gon: {"error": "..."}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> handle(ApiException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> handle(MethodArgumentNotValidException e) {
        FieldError loi = e.getBindingResult().getFieldError();
        String thongBao = loi == null ? "du lieu khong hop le" : loi.getField() + ": " + loi.getDefaultMessage();
        return ResponseEntity.badRequest().body(Map.of("error", thongBao));
    }

    // Hai request dong thoi cung dang ky mot username thi kiem tra truoc trong
    // AuthService khong chan duoc; rang buoc UNIQUE cua database moi la chot chan.
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> handle(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "username hoac email da ton tai"));
    }
}
