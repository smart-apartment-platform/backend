package vn.edu.srp.billing;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Page<Invoice> findAllBy(Pageable pageable);
    boolean existsByApartmentCodeAndPeriod(String apartmentCode, String period);
    Optional<Invoice> findByCode(String code);
    java.util.List<Invoice> findByStatusAndDueDateBefore(String status, java.time.LocalDate ngay);

    /**
     * Hoa don ket PROCESSING ma khong con don MoMo nao con han. Task 6 la cho DUY NHAT ghi
     * PROCESSING nen no chiu trach nhiem cho moi loi ra; day la luoi cuoi cho nhung loi ra khong
     * co ai bao tin: cu dan mo trang MoMo roi dong tab, khong IPN, khong quay lai goi startMoMo.
     * Khong go thi hoa don ket vinh vien va {@link QuaHanJob} chi quet UNPAID nen no cung khong
     * bao gio thanh OVERDUE.
     *
     * <p>Truy van CHI doc trang thai don, KHONG dung toi hang payment: mot don PENDING het han
     * van co the nhan tien (xem V6__payment_idempotency.sql) va danh FAILED no o day la tu mo ra
     * dung cai lo Task 6 sinh ra de bit. Doi trang thai hoa don la viec hien thi, hoan tac duoc
     * bang mot IPN ve sau.
     *
     * <p>{@code p.expiresAt > :now} tren hang co expires_at NULL (moi hang payment co truoc V6)
     * cho ra UNKNOWN nen hang do khong lot vao exists — dung y muon: don khong han la don chac
     * chan da chet.
     */
    @org.springframework.data.jpa.repository.Query(
            "select i from Invoice i where i.status = 'PROCESSING' and not exists ("
          + "  select p.id from Payment p where p.invoiceId = i.id and p.status = 'PENDING' "
          + "    and p.method = 'MOMO' and p.expiresAt > :now)")
    java.util.List<Invoice> findProcessingKhongConDonMoMoSong(
            @org.springframework.data.repository.query.Param("now") java.time.Instant now);
}
