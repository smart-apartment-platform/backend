package vn.edu.srp.billing.repository;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.billing.service.DueSoonJob;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.service.OverdueInvoiceProcessor;
import vn.edu.srp.billing.service.OverdueJob;
import vn.edu.srp.billing.service.OverdueReminderJob;
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Page<Invoice> findAllBy(Pageable pageable);
    Page<Invoice> findByStatusIn(java.util.Collection<String> statuses, Pageable pageable);

    /** Loc theo can (khong phan biet hoa thuong) va/hoac ky; chuoi rong = khong loc truong do. */
    @org.springframework.data.jpa.repository.Query("""
            select i from Invoice i where i.status in :statuses
              and (:apartmentCode = '' or upper(i.apartmentCode) = :apartmentCode)
              and (:period = '' or i.period = :period)""")
    Page<Invoice> timTheoCanKy(@org.springframework.data.repository.query.Param("statuses") java.util.Collection<String> statuses,
                               @org.springframework.data.repository.query.Param("apartmentCode") String apartmentCode,
                               @org.springframework.data.repository.query.Param("period") String period, Pageable pageable);
    long countByStatus(String status);
    long countByPeriod(String period);
    long countByPeriodAndStatus(String period, String status);

    /** Bao cao thu phi (P0-5): ky "YYYY-MM" so sanh theo chuoi dung thu tu thoi gian. */
    java.util.List<Invoice> findByPeriodBetweenOrderByPeriodAscCodeAsc(String from, String to);
    boolean existsByApartmentCodeAndPeriod(String apartmentCode, String period);
    java.util.List<Invoice> findByStatusAndDueDateBefore(String status, java.time.LocalDate date);

    /** DueSoonJob: hoa don UNPAID co han trong [from, to] va chua nhac sap han. */
    java.util.List<Invoice> findByStatusAndDueDateBetweenAndDueSoonNotifiedAtIsNull(
            String status, java.time.LocalDate from, java.time.LocalDate to);

    /**
     * OverdueReminderJob: hoa don OVERDUE den luot nhac lai. Chua nhac lan nao thi tinh tu han
     * (OverdueJob bao qua han ngay han+1, nen han truoc {@code dueBefore} = da 7 ngay ke tu thong bao
     * qua han); da nhac thi lan nhac cuoi phai truoc {@code remindedBefore}.
     */
    @org.springframework.data.jpa.repository.Query(
            "select i from Invoice i where i.status = 'OVERDUE' and ("
          + "(i.overdueRemindedAt is null and i.dueDate < :dueBefore) or i.overdueRemindedAt < :remindedBefore)")
    java.util.List<Invoice> findOverdueDueForReminder(
            @org.springframework.data.repository.query.Param("dueBefore") java.time.LocalDate dueBefore,
            @org.springframework.data.repository.query.Param("remindedBefore") java.time.Instant remindedBefore);

    /**
     * Nhap chi so dien nuoc: id/trang thai hoa don cua mot can trong mot ky (UNIQUE apartment_code,
     * period). Tra ve gia tri vo huong chu khong phai entity, de entity chua nam trong persistence
     * context khi duong ghi doc lai bang {@link #findByIdForUpdate} — neu da nam san, Hibernate tra
     * lai ban cu da doc truoc luc lay khoa va phep kiem lai trang thai thanh vo nghia.
     */
    @org.springframework.data.jpa.repository.Query(
            "select i.id from Invoice i where i.apartmentCode = :apt and i.period = :period")
    Optional<UUID> findIdByApartmentCodeAndPeriod(@org.springframework.data.repository.query.Param("apt") String apartmentCode,
                                                  @org.springframework.data.repository.query.Param("period") String period);

    @org.springframework.data.jpa.repository.Query(
            "select i.status from Invoice i where i.apartmentCode = :apt and i.period = :period")
    Optional<String> findStatusByApartmentCodeAndPeriod(@org.springframework.data.repository.query.Param("apt") String apartmentCode,
                                                        @org.springframework.data.repository.query.Param("period") String period);

    /** Mau nhap chi so: chi so moi dien/nuoc cua ky truoc, theo can (bo hoa don da huy). */
    @org.springframework.data.jpa.repository.Query(
            "select i.apartmentCode, it.feeTypeCode, it.chiSoMoi from Invoice i join i.items it "
          + "where i.period = :period and i.status <> 'CANCELLED' "
          + "and it.feeTypeCode in ('ELECTRIC','WATER') and it.chiSoMoi is not null")
    java.util.List<Object[]> findMeterReadings(@org.springframework.data.repository.query.Param("period") String period);

    Page<Invoice> findByApartmentCode(String apartmentCode, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriod(String apartmentCode, String period, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndStatus(String apartmentCode, String status, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriodAndStatus(String apartmentCode, String period,
                                                        String status, Pageable pageable);

    /** Tong gia tri hoa don khong bi huy, dung cho bao cao thu phi cua quan ly. */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.status <> 'CANCELLED'")
    long sumGiaTriHoaDonChuaHuy();

    /** Nhu {@link #sumGiaTriHoaDonChuaHuy()} nhung chi trong mot ky "YYYY-MM". */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.status <> 'CANCELLED' and i.period = :ky")
    long sumGiaTriHoaDonChuaHuyTheoKy(@org.springframework.data.repository.query.Param("ky") String period);

    /**
     * Phan con no cua mot can ho: tong cac hoa don chua thu xong TRU cac khoan da thu mot phan
     * (payment SUCCEEDED) tren chinh cac hoa don do — trung cach PaymentService tinh "con no".
     */
    default long sumDue(String apartmentCode) {
        return sumTongHoaDonChuaThu(apartmentCode) - sumDaThuTrenHoaDonChuaThu(apartmentCode);
    }

    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.apartmentCode = :ma "
          + "and i.status in ('UNPAID','OVERDUE','PROCESSING')")
    long sumTongHoaDonChuaThu(@org.springframework.data.repository.query.Param("ma") String apartmentCode);

    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(p.amount), 0) from Payment p where p.status = 'SUCCEEDED' and p.invoiceId in "
          + "(select i.id from Invoice i where i.apartmentCode = :ma and i.status in ('UNPAID','OVERDUE','PROCESSING'))")
    long sumDaThuTrenHoaDonChuaThu(@org.springframework.data.repository.query.Param("ma") String apartmentCode);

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
