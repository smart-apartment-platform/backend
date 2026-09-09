package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByInvoiceIdAndStatus(UUID invoiceId, String status);

    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'MOMO'")
    Optional<Payment> findPendingMoMo(@org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);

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
}
