package vn.edu.srp.billing;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Page<Invoice> findAllBy(Pageable pageable);
    long countByStatus(String status);

    /** Bao cao thu phi (P0-5): ky "YYYY-MM" so sanh theo chuoi dung thu tu thoi gian. */
    java.util.List<Invoice> findByPeriodBetweenOrderByPeriodAscCodeAsc(String from, String to);
    boolean existsByApartmentCodeAndPeriod(String apartmentCode, String period);
    Optional<Invoice> findByCode(String code);
    java.util.List<Invoice> findByStatusAndDueDateBefore(String status, java.time.LocalDate date);

    /** DueSoonJob: hoa don UNPAID co han trong [from, to] va chua nhac sap han. */
    java.util.List<Invoice> findByStatusAndDueDateBetweenAndDueSoonNotifiedAtIsNull(
            String status, java.time.LocalDate from, java.time.LocalDate to);

    Page<Invoice> findByApartmentCode(String apartmentCode, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriod(String apartmentCode, String period, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndStatus(String apartmentCode, String status, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriodAndStatus(String apartmentCode, String period,
                                                        String status, Pageable pageable);

    /** Tong gia tri hoa don khong bi huy, dung cho bao cao thu phi cua quan ly. */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.status <> 'CANCELLED'")
    long sumGiaTriHoaDonChuaHuy();

    /** Tong tien cac hoa don chua thu duoc cua mot can ho. */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.apartmentCode = :ma "
          + "and i.status in ('UNPAID','OVERDUE','PROCESSING')")
    long sumDue(@org.springframework.data.repository.query.Param("ma") String apartmentCode);

    /**
     * Doc co KHOA HANG, dung tren cac duong GHI TIEN (settle, recordManual). Chot hoa don la
     * mot phep doc-roi-ghi: cong tong cac payment SUCCEEDED roi so voi total_amount roi doi trang
     * thai. Khong khoa thi hai khoan tien cua cung mot hoa don chot song song deu thay "chua PAID"
     * va deu phat payment.received.
     *
     * <p>THU TU KHOA CO DINH: khoa payment TRUOC
     * ({@link PaymentRepository#findByOurOrderIdForUpdate} hoac
     * {@link PaymentRepository#findPendingMoMoForUpdate}), hoa don SAU. Khoa nguoc thu tu gay
     * deadlock voi cac duong con lai.
     *
     * <p>PHAM VI: moi duong doi trang thai hoa don theo yeu cau cua MOT hoa don deu di qua day —
     * settle, recordManual, reserveOrder, releaseInvoiceFromProcessing, InvoiceService.update va
     * {@code OverdueInvoiceProcessor.markOneOverdue}.
     *
     * <p>{@link OverdueJob} van quet ca lo bang {@link #findByStatusAndDueDateBefore} KHONG khoa —
     * do la buoc TIM, khong phai buoc GHI. {@code OverdueInvoiceProcessor} doc lai qua day truoc
     * khi ghi OVERDUE, nen mot anh chup da qua han luc quet nhung da duoc IPN/thu tien mat chot
     * PAID truoc khi toi luot ghi se bi bo qua thay vi bi dap OVERDUE len.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);

    /**
     * Hoa don ket PROCESSING ma khong con don MoMo nao con han. Task 6 la cho DUY NHAT ghi
     * PROCESSING nen no chiu trach nhiem cho moi loi ra; day la luoi cuoi cho nhung loi ra khong
     * co ai bao tin: cu dan mo trang MoMo roi dong tab, khong IPN, khong quay lai goi startMoMo.
     * Khong go thi hoa don ket vinh vien va {@link OverdueJob} chi quet UNPAID nen no cung khong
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
    java.util.List<Invoice> findProcessingWithNoLiveMomoOrder(
            @org.springframework.data.repository.query.Param("now") java.time.Instant now);
}
