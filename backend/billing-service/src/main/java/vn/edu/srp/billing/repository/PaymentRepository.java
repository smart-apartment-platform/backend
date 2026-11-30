package vn.edu.srp.billing.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.srp.billing.dto.PendingBankTransferResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.service.PaymentService;
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByInvoiceIdAndStatus(UUID invoiceId, String status);
    List<Payment> findByInvoiceId(UUID invoiceId);

    /** Bao cao thu phi (P0-5): moi giao dich theo trang thai cua mot lo hoa don. */
    List<Payment> findByInvoiceIdInAndStatus(java.util.Collection<UUID> invoiceIds, String status);

    /** Tong giao dich da thu cua cac hoa don chua huy, dung cho bao cao doanh thu. */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(p.amount), 0) from Payment p, Invoice i "
          + "where p.invoiceId = i.id and p.status = 'SUCCEEDED' and i.status <> 'CANCELLED'")
    long sumGiaoDichDaThuTrenHoaDonChuaHuy();

    /** Nhu tren nhung chi hoa don cua mot ky "YYYY-MM". */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(p.amount), 0) from Payment p, Invoice i "
          + "where p.invoiceId = i.id and p.status = 'SUCCEEDED' and i.status <> 'CANCELLED' and i.period = :ky")
    long sumGiaoDichDaThuTheoKy(@org.springframework.data.repository.query.Param("ky") String period);

    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'MOMO'")
    Optional<Payment> findPendingMoMo(@org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);

    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'BANK_TRANSFER'")
    Optional<Payment> findPendingBankTransfer(
            @org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'BANK_TRANSFER'")
    Optional<Payment> findPendingBankTransferForUpdate(
            @org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);

    @org.springframework.data.jpa.repository.Query(
            "select new vn.edu.srp.billing.dto.PendingBankTransferResponse(" +
            "p.id, i.id, i.code, i.apartmentCode, p.amount, p.createdAt, p.transferChannel) " +
            "from Payment p, Invoice i where p.invoiceId = i.id " +
            "and p.method = 'BANK_TRANSFER' and p.status = 'PENDING' order by p.createdAt asc")
    List<PendingBankTransferResponse> findPendingBankTransfers();

    /**
     * Doc co KHOA HANG. Chi @Transactional KHONG du: duoi READ COMMITTED, hai IPN cung
     * orderId (MoMo CO retry va giao IPN at-least-once) deu doc thay PENDING, deu vuot qua guard
     * cua settle() roi cung ghi SUCCEEDED va cung phat payment.received — he thong duoc bao la hoa
     * don thu duoc tien hai lan.
     *
     * <p>THU TU KHOA CO DINH tren moi duong ghi tien: payment TRUOC, hoa don SAU
     * ({@link InvoiceRepository#findByIdForUpdate}). Khoa nguoc thu tu o bat ky duong nao la mo ra
     * deadlock voi cac duong con lai.
     *
     * <p>PESSIMISTIC_WRITE tren Postgres duoc Hibernate dich thanh {@code FOR NO KEY UPDATE}, chu
     * khong phai {@code FOR UPDATE}. Du: hai lenh {@code FOR NO KEY UPDATE} tren cung mot hang van
     * chan nhau (va chan ca UPDATE thuong), no chi khong chan khoa khoa ngoai.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Payment p where p.ourOrderId = :orderId")
    Optional<Payment> findByOurOrderIdForUpdate(
            @org.springframework.data.repository.query.Param("orderId") String orderId);

    /**
     * Chi de tra loi "co don nao mang orderId nay khong", truoc khi duong xac nhan goi ra MoMo
     * (xem {@link PaymentService#validateOrderExists}). Tra ve boolean chu KHONG phai entity Payment,
     * nen bat bien "moi lan doc Payment theo orderId deu la doc CO KHOA" o tren van nguyen ven:
     * khong the lo tay ghi len thu khong doc ra.
     */
    boolean existsByOurOrderId(String orderId);

    /**
     * Ban co khoa cua {@link #findPendingMoMo}, cho duong thu tien mat (recordManual) — no vo hieu
     * don MoMo dang cho, tuc la mot phep doc-roi-ghi tren dung hang ma settle() dang chot.
     *
     * <p>FOR UPDATE o day con lam mot viec nua ngoai chong deadlock: Postgres cho lay duoc khoa
     * roi DOI CHIEU LAI dieu kien WHERE voi phien ban moi nhat cua hang. Neu mot IPN vua chot don
     * do thanh SUCCEEDED, hang khong con khop {@code status = 'PENDING'} nua nen khong tra ve, va
     * ta khong ghi de FAILED len mot khoan tien da thu.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'MOMO'")
    Optional<Payment> findPendingMoMoForUpdate(
            @org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);

    // --- duong /toi cua cu dan (cay 3.3) ---
    //
    // Bang payment CHI co invoice_id, khong co apartment_code, nen moi truy van phia cu dan deu
    // phai join sang invoice. Dieu kien can ho nam NGAY TRONG truy van chu khong loc o tang dich
    // vu: cung ly do voi javadoc cua CuDanService — chi can mot lan quen goi ham loc la cu dan
    // doc duoc giao dich cua ca toa nha. O day compiler khong the quen, vi khong ton tai phien
    // ban truy van nao KHONG mang :ma.
    //
    // He qua thu hai, cung quan trong: "khong ton tai" va "cua can khac" deu ra ket qua RONG,
    // nen cho goi chi co MOT nhanh loi de viet — 404 cua hai truong hop trung khit tu dong,
    // khong the lech nhau vi so xuat.

    /**
     * Lich su giao dich cua mot can ho trong khoang [tu, den). Sap xep DESC theo createdAt ngay
     * trong truy van thay vi qua {@code Sort} cua Pageable: menh de FROM co HAI goc (Payment,
     * Invoice) nen viec Spring Data tu doan alias cho "createdAt" la khong can thiet phai dat cuoc.
     *
     * <p>Loc theo {@code createdAt} chu khong phai {@code paidAt}: don PENDING va FAILED khong co
     * paidAt, ma cu dan can thay ca nhung lan tra hut trong lich su.
     */
    @org.springframework.data.jpa.repository.Query(
            value = "select p from Payment p, Invoice i "
                  + "where p.invoiceId = i.id and i.apartmentCode = :ma "
                  + "and p.createdAt >= :tu and p.createdAt < :den "
                  + "order by p.createdAt desc",
            countQuery = "select count(p) from Payment p, Invoice i "
                  + "where p.invoiceId = i.id and i.apartmentCode = :ma "
                  + "and p.createdAt >= :tu and p.createdAt < :den")
    org.springframework.data.domain.Page<Payment> apartmentHistory(
            @org.springframework.data.repository.query.Param("ma") String apartmentCode,
            @org.springframework.data.repository.query.Param("tu") java.time.Instant from,
            @org.springframework.data.repository.query.Param("den") java.time.Instant to,
            org.springframework.data.domain.Pageable pageable);

    /** Chi tiet mot giao dich, chi khi no thuoc can ho dang hoi. */
    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p, Invoice i "
          + "where p.invoiceId = i.id and p.id = :id and i.apartmentCode = :ma")
    Optional<Payment> findByIdAndApartmentCode(
            @org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("ma") String apartmentCode);

    /**
     * Can ho so huu mot giao dich, de kiem quyen truoc khi cho cu dan goi confirm.
     *
     * <p>CO Y tra ve mot chuoi chu KHONG phai entity Payment. Task 7 da XOA
     * {@code findByOurOrderId} (ban khong khoa) de compiler giu bat bien "moi lan doc Payment
     * theo orderId deu la doc CO KHOA, vi moi lan doc do deu dan toi mot phep ghi tien". Them lai
     * mot ban khong khoa tra ve Payment se pha bat bien do. Doc co khoa cung khong dung: phep
     * kiem quyen nay chay o mot transaction khac (va ket thuc truoc) transaction cua confirm(),
     * nen khoa lay o day nha ra ngay — chi ton them thoi gian giu khoa ma khong bao ve gi.
     * Truy van nay tra ve du dung mot chuoi, khong the lo tay ghi len.
     */
    @org.springframework.data.jpa.repository.Query(
            "select i.apartmentCode from Payment p, Invoice i "
          + "where p.invoiceId = i.id and p.ourOrderId = :orderId")
    Optional<String> apartmentCodeByOrderId(
            @org.springframework.data.repository.query.Param("orderId") String orderId);
}
