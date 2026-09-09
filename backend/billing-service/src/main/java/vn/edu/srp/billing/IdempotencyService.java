package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * Chay mot thao tac dung mot lan cho moi Idempotency-Key.
 *
 * <p>CLAIM-FIRST: chen ban ghi khoa TRUOC khi chay viec (repo.chiemKhoa, INSERT ... ON CONFLICT
 * DO NOTHING). findById-roi-save la check-then-act — hai request cung khoa deu thay rong roi
 * cung chay, dung cai bay ma spec nay di sua o settle().
 *
 * <p>Chen duoc thi minh la nguoi xu ly; chen truot thi doc ban ghi cu ra tra ve (cung body ->
 * ket qua cu; khac body -> 422; chua xong -> 409). Viec that bai thi nha khoa de lan sau con
 * thu lai duoc, khong ket vinh vien o 409.
 *
 * <p>repo.chiemKhoa/ghiKetQua/nhaKhoa mang @Transactional(REQUIRES_NEW) NGAY TREN PHUONG THUC
 * repository (xem {@link IdempotencyKeyRepository}) thay vi qua mot bean rieng: goi repo.xxx(...)
 * o day la goi qua MOT BEAN KHAC (repository la proxy rieng cua no), khong phai self-invocation
 * trong cung class, nen giao dich REQUIRES_NEW van chan duoc va COMMIT that truoc khi viec nghiep
 * vu chay — dung cai bay ma Spring proxy khong chan duoc loi goi noi bo cung class (xem
 * QuaHanJob/QuaHanInvoiceProcessor va PaymentIpnLogWriter).
 */
@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repo;
    private final ObjectMapper json;

    IdempotencyService(IdempotencyKeyRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    public Object chay(String key, String endpoint, String body, Supplier<Object> viec) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thieu hoac sai header Idempotency-Key");
        }
        String hash = bam(body == null ? "" : body);

        if (repo.chiemKhoa(key, endpoint, hash) == 0) return ketQuaCu(key, hash);

        try {
            Object ketQua = viec.get();
            repo.ghiKetQua(key, json.writeValueAsString(ketQua));
            return ketQua;
        } catch (Exception e) {
            repo.nhaKhoa(key);   // that bai -> nha khoa, neu khong lan sau ket vinh vien o 409
            if (e instanceof RuntimeException re) throw re;
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong luu duoc ket qua");
        }
    }

    private Object ketQuaCu(String key, String hash) {
        IdempotencyKey daCo = repo.findById(key).orElseThrow(() ->
                new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau"));
        if (!hash.equals(daCo.getRequestHash())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key da dung cho mot yeu cau khac");
        }
        if (daCo.getResponseBody() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau");
        }
        try {
            return json.readTree(daCo.getResponseBody());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong doc lai duoc ket qua da luu");
        }
    }

    public static String bam(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 khong kha dung", e);
        }
    }
}
