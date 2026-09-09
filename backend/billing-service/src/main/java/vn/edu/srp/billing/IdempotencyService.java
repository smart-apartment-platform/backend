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

    /** Endpoint tra 200 va nguoi goi tu xu ly kieu ket qua. */
    public Object chay(String key, String endpoint, String body, Supplier<Object> viec) {
        return chay(key, endpoint, body, HttpStatus.OK, Object.class, viec::get);
    }

    /**
     * Ban co kieu: ket qua phat lai tu ban ghi cu duoc doi ve dung {@code kieu} thay vi de nguoi
     * goi tu do JsonNode ra. Khong co no, moi endpoint dung idempotency phai tu viet lai mot doan
     * "neu la DTO thi cast, neu khong thi boc tung truong cua JsonNode" — sai mot truong o do la
     * lan phat lai tra ve du lieu khuyet ma khong ai bao loi.
     *
     * @param maTrangThai ma HTTP cua endpoint, duoc ghi vao idempotency_key.status_code
     */
    public <T> T chay(String key, String endpoint, String body, HttpStatus maTrangThai,
                      Class<T> kieu, Supplier<T> viec) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thieu hoac sai header Idempotency-Key");
        }
        String hash = bam(body == null ? "" : body);

        if (repo.chiemKhoa(key, endpoint, hash) == 0) return doiKieu(ketQuaCu(key, hash), kieu);

        try {
            T ketQua = viec.get();
            repo.ghiKetQua(key, json.writeValueAsString(ketQua), maTrangThai.value());
            return ketQua;
        } catch (Throwable e) {
            // Throwable chu KHONG phai Exception: mot Error (OutOfMemory, StackOverflow, loi nap
            // lop) bay qua day ma khong nha khoa se de lai hang khoa DA COMMIT voi response_body
            // NULL — va moi lan thu lai sau do deu roi vao nhanh "yeu cau truoc dang duoc xu ly"
            // cua ketQuaCu, tuc la khoa do KET VINH VIEN o 409.
            repo.nhaKhoa(key);
            if (e instanceof RuntimeException re) throw re;
            if (e instanceof Error err) throw err;
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong luu duoc ket qua");
        }
    }

    private <T> T doiKieu(Object ketQua, Class<T> kieu) {
        if (kieu.isInstance(ketQua)) return kieu.cast(ketQua);
        try {
            return json.convertValue(ketQua, kieu);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong doc lai duoc ket qua da luu");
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
