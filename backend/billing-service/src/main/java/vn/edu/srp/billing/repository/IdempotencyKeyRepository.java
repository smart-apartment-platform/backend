package vn.edu.srp.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.entity.IdempotencyKey;
import vn.edu.srp.billing.service.IdempotencyService;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;

/**
 * acquireLock/recordResult/releaseLock mang @Transactional(REQUIRES_NEW) NGAY TREN PHUONG THUC repository,
 * khong boc qua mot bean rieng nhu OverdueInvoiceProcessor/PaymentIpnLogWriter. Day la lua chon
 * KHAC voi ghi chu trong brief (tach sang bean IdempotencyStore) — ly do: IdempotencyServiceTest
 * dung `new IdempotencyService(repo, new ObjectMapper())` (2 tham so) va verify thang tren mock
 * repo; mot IdempotencyStore duoc IdempotencyService tu `new` ra trong constructor 2-tham-so do
 * se la POJO khong qua Spring container — @Transactional tren no VO TAC DUNG, dung ngay cai bay
 * self-invocation ma no dinh tranh, chi la o mot lop khac.
 *
 * <p>Repository Spring Data JPA thi KHONG co van de do: chinh no da la MOT PROXY rieng (Spring
 * boc repository interface bang TransactionalRepositoryProxyPostProcessor), tach biet voi proxy
 * cua IdempotencyService. IdempotencyService goi repo.acquireLock(...) la goi qua bien tham chieu
 * repo — MOT BEAN KHAC, khong phai this — nen proxy nay van chan duoc va giao dich REQUIRES_NEW
 * van COMMIT that truoc khi tra ve. Day la hanh vi duoc Spring Data JPA tai lieu hoa chinh thuc
 * (muc "Transactional Query Methods": khai bao @Transactional ngay tren phuong thuc repository
 * de ghi de propagation mac dinh).
 */
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {

    /**
     * CHIEM khoa truoc khi chay viec. Tra 1 neu chen duoc (minh la nguoi xu ly),
     * 0 neu da co ai chiem. KHONG dung findById-roi-save: do la check-then-act,
     * hai request cung khoa deu thay rong roi cung chay — dung cai bay ma spec nay di sua.
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = "insert into billing.idempotency_key(key, endpoint, request_hash, created_at) "
                 + "values (:key, :endpoint, :hash, now()) on conflict (key) do nothing",
           nativeQuery = true)
    int acquireLock(@Param("key") String key, @Param("endpoint") String endpoint, @Param("hash") String hash);

    /**
     * Ma trang thai la THAM SO, khong dong cung 200. Endpoint dau tien dung idempotency
     * ({@code POST /invoices/toi/{id}/pay/momo}) tra 200, nhung {@code POST /invoices/{id}/payments}
     * tra 201 CREATED — ghi cung 200 cho ca hai la de lai du lieu doi soat SAI ngay tren bang
     * duoc dung de doi soat.
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = "update billing.idempotency_key set status_code = :ma, "
                 + "response_body = cast(:body as jsonb) where key = :key", nativeQuery = true)
    int recordResult(@Param("key") String key, @Param("body") String body, @Param("ma") int statusCode);

    /** Viec that bai -> nha khoa, neu khong lan sau se ket vinh vien o 409. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = "delete from billing.idempotency_key where key = :key and response_body is null",
           nativeQuery = true)
    int releaseLock(@Param("key") String key);
}
