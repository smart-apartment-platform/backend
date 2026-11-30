package vn.edu.srp.billing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.Supplier;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.IdempotencyKey;
import vn.edu.srp.billing.repository.IdempotencyKeyRepository;

/**
 * Chay mot thao tac dung mot lan cho moi Idempotency-Key.
 *
 * <p>CLAIM-FIRST: chen ban ghi khoa TRUOC khi chay viec (repo.chiemKhoa, INSERT ... ON CONFLICT
 * DO NOTHING). findById-roi-save la check-then-act — hai request cung khoa deu thay rong roi
 * cung chay, dung cai bay ma spec nay di sua o settle().
 *
 * <p>Chen duoc thi minh la nguoi xu ly; chen truot thi doc ban ghi cu ra tra ve (cung body ->
 * ket qua cu; khac body -> 422; chua xong -> 409). CHINH viec that bai thi nha khoa de lan sau
 * con thu lai duoc, khong ket vinh vien o 409 — nhung viec DA CHAY XONG ma buoc ghi ket qua hong
 * thi khoa PHAI o lai (xem khoi try thu hai trong {@link #run}).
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

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private final IdempotencyKeyRepository repo;
    private final ObjectMapper json;

    public IdempotencyService(IdempotencyKeyRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    /** Endpoint tra 200 va nguoi goi tu xu ly kieu ket qua. */
    public Object run(String key, String endpoint, String body, Supplier<Object> action) {
        return run(key, endpoint, body, HttpStatus.OK, Object.class, action::get);
    }

    /**
     * Ban co kieu: ket qua phat lai tu ban ghi cu duoc doi ve dung {@code responseType} thay vi de nguoi
     * goi tu do JsonNode ra. Khong co no, moi endpoint dung idempotency phai tu viet lai mot doan
     * "neu la DTO thi cast, neu khong thi boc tung truong cua JsonNode" — sai mot truong o do la
     * lan phat lai tra ve du lieu khuyet ma khong ai bao loi.
     *
     * @param httpStatus ma HTTP cua endpoint, duoc ghi vao idempotency_key.status_code
     */
    public <T> T run(String key, String endpoint, String body, HttpStatus httpStatus,
                      Class<T> responseType, Supplier<T> action) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thieu hoac sai header Idempotency-Key");
        }
        String hash = sha256Hex(body == null ? "" : body);

        if (repo.acquireLock(key, endpoint, hash) == 0) return previousResult(key, hash, responseType);

        T result;
        try {
            result = action.get();
        } catch (Throwable e) {
            // CHI o day moi duoc nha khoa: viec CHUA chay xong nen chua co gi de bao ve.
            //
            // Throwable chu KHONG phai Exception: mot Error (OutOfMemory, StackOverflow, loi nap
            // lop) bay qua day ma khong nha khoa se de lai hang khoa DA COMMIT voi response_body
            // NULL — va moi lan thu lai sau do deu roi vao nhanh "yeu cau truoc dang duoc xu ly"
            // cua ketQuaCu, tuc la khoa do KET VINH VIEN o 409.
            repo.releaseLock(key);
            if (e instanceof RuntimeException re) throw re;
            if (e instanceof Error err) throw err;
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong luu duoc ket qua");
        }

        // TU DAY TRO XUONG TUYET DOI KHONG NHA KHOA. viec.get() da tra ve, ma viec la mot bean
        // KHAC co @Transactional (recordManual, startMoMo) — no da COMMIT that, tien da duoc ghi.
        // nhaKhoa() xoa dung hang vua chiem (`where response_body is null`), nen lan thu lai cung
        // Idempotency-Key se chiem duoc khoa MOI va chay viec LAN HAI: hai khoan thu tren cung
        // mot hoa don, tu mot loi DB thoang qua. De khoa o lai thi lan thu lai nhan 409 — kho
        // chiu, nhung khong mat tien va doi soat duoc.
        try {
            repo.recordResult(key, json.writeValueAsString(result), httpStatus.value());
        } catch (Throwable e) {
            log.error("Idempotency-Key '{}' (endpoint {}): viec DA CHAY XONG (va da commit) nhung "
                    + "khong ghi duoc ket qua. Hang khoa nam lai voi response_body NULL, nen moi "
                    + "lan thu lai cung khoa nay se nhan 409 — CO Y, de khong thu tien lan hai. "
                    + "Can doi soat tay: neu giao dich da vao so thi xoa hang khoa nay.", key, endpoint, e);
            if (e instanceof RuntimeException re) throw re;
            if (e instanceof Error err) throw err;
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong luu duoc ket qua");
        }
        return result;
    }

    private <T> T previousResult(String key, String hash, Class<T> responseType) {
        IdempotencyKey existing = repo.findById(key).orElseThrow(() ->
                new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau"));
        if (!hash.equals(existing.getRequestHash())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key da dung cho mot yeu cau khac");
        }
        if (existing.getResponseBody() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau");
        }
        try {
            // Deserialize truc tiep tu chuoi JSON. Neu readTree/convertValue duoc dung,
            // cac so thap phan (dac biet Instant co nanosecond) co the bi rut qua DoubleNode
            // va bi lech khi phat lai ket qua idempotency.
            return json.readValue(existing.getResponseBody(), responseType);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong doc lai duoc ket qua da luu");
        }
    }

    public static String sha256Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 khong kha dung", e);
        }
    }
}
