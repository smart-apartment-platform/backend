package vn.edu.srp.billing;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Don trang thai hoa don theo lich: go hoa don ket o PROCESSING, roi chuyen hoa don UNPAID da
 * qua han sang OVERDUE.
 *
 * <p>@EnableScheduling da bat san o BillingServiceApplication cho OutboxPublisher —
 * khong can them cau hinh.
 */
@Component
public class QuaHanJob {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(QuaHanJob.class);

    private final InvoiceRepository invoices;
    private final QuaHanInvoiceProcessor xuLyHoaDon;
    private final PaymentService payments;

    QuaHanJob(InvoiceRepository invoices, QuaHanInvoiceProcessor xuLyHoaDon, PaymentService payments) {
        this.invoices = invoices; this.xuLyHoaDon = xuLyHoaDon; this.payments = payments;
    }

    @Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
    public int danhDauQuaHan() {
        goHoaDonKetXuLy();
        List<Invoice> quaHan;
        try {
            quaHan = invoices.findByStatusAndDueDateBefore("UNPAID", LocalDate.now());
        } catch (Exception e) {
            // Job chay theo lich, khong ai bat ngoai kia: truy van hong (mat ket noi DB,
            // timeout, pool can) khong duoc nem tiep, chi ghi log va coi nhu khong co gi de xu ly.
            log.error("Truy van hoa don qua han that bai", e);
            return 0;
        }
        int thanhCong = 0;
        for (Invoice inv : quaHan) {
            try {
                // danhDauMotHoaDon doc lai CO KHOA roi moi quyet dinh (xem QuaHanInvoiceProcessor);
                // false nghia la hoa don da bi mot IPN/lan thu tien khac chot truoc luc job toi
                // luot no — do la BO QUA, khong phai THAT BAI, nen khong duoc dem vao thanhCong.
                if (xuLyHoaDon.danhDauMotHoaDon(inv)) thanhCong++;
            } catch (Exception e) {
                // Job chay theo lich, khong ai bat ngoai kia: mot hoa don loi (vi du outbox
                // khong serialize duoc) phai duoc nuot va ghi log o day, khong duoc nem tiep de
                // khong lam ca job dung han gio sau vinh vien. Giao dich rieng cua hoa don nay
                // (xem QuaHanInvoiceProcessor) da rollback dung mot minh no, khong dung tiep.
                log.error("Danh dau qua han that bai cho hoa don id={}", inv.getId(), e);
            }
        }
        if (thanhCong > 0) log.info("Da danh dau {} hoa don qua han", thanhCong);
        return thanhCong;
    }

    /**
     * Luoi cuoi cho hoa don ket PROCESSING. Phai chay TRUOC vong quet ben tren, vi vong do chi
     * nhin thay status='UNPAID': mot hoa don ket PROCESSING khong bao gio thanh OVERDUE.
     *
     * <p>Hau het loi ra khoi PROCESSING deu co ai do bao tin (MoMo loi -> goHoaDonKhoiXuLy, IPN
     * that bai -> settle, thu tien mat -> recordManual). Con lai mot loi ra khong ai bao: cu dan
     * mo trang MoMo roi dong tab. Vong nay don dung nhung hoa don do.
     *
     * <p>Chi doi trang thai HOA DON, khong dung toi hang payment: mot don PENDING het han van co
     * the nhan tien, va IPN ve sau van chot duoc no thanh PAID.
     */
    private void goHoaDonKetXuLy() {
        List<Invoice> ket;
        try {
            ket = invoices.findProcessingKhongConDonMoMoSong(java.time.Instant.now());
        } catch (Exception e) {
            log.error("Truy van hoa don ket PROCESSING that bai", e);
            return;
        }
        int daGo = 0;
        for (Invoice inv : ket) {
            try {
                payments.goHoaDonKhoiXuLy(inv.getId());
                daGo++;
            } catch (Exception e) {
                // Nhu vong quet qua han: mot hoa don loi khong duoc chan nhung hoa don con lai,
                // va TUYET DOI khong duoc lam ca job dung — no la duong duy nhat go trang thai nay.
                log.error("Khong go duoc hoa don khoi PROCESSING. invoiceId={}", inv.getId(), e);
            }
        }
        if (daGo > 0) log.info("Da go {} hoa don ket o PROCESSING", daGo);
    }
}
