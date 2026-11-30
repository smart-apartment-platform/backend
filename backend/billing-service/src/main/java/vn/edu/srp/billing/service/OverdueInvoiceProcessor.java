package vn.edu.srp.billing.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Danh dau OVERDUE cho MOT hoa don, trong giao dich rieng cua no (goi tu {@link OverdueJob}).
 *
 * <p>Tach rieng bean nay vi hai ly do: (1) {@code OutboxRecorder.record()} la
 * {@code @Transactional(propagation = MANDATORY)} — neu no nem, giao dich dang mo bi danh dau
 * rollback-only ngay lap tuc, du co try/catch bao ben ngoai hay khong, nen khong the goi ca lo
 * hoa don trong MOT transaction lon; (2) {@code @Transactional} goi noi bo trong cung class
 * (self-invocation) khong di qua AOP proxy cua Spring nen khong co tac dung. Vi vay moi hoa don
 * chay trong giao dich REQUIRES_NEW cua mot bean khac: hoa don loi chi rollback rieng no, khong
 * keo theo nhung hoa don con lai trong cung mot lan chay job.
 */
@Component
public class OverdueInvoiceProcessor {

    private final InvoiceRepository invoices;
    private final OutboxRecorder outbox;

    OverdueInvoiceProcessor(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices;
        this.outbox = outbox;
    }

    /**
     * @param inv anh chup tu vong quet khong khoa cua {@link OverdueJob} — chi dung de lay id, KHONG
     *            dung truc tiep gia tri status/field khac cua no de quyet dinh hay ghi.
     * @return true neu hoa don THUC SU duoc chuyen sang OVERDUE trong lan goi nay; false neu bi bo
     *         qua vi khi doc lai CO KHOA no khong con o UNPAID nua (mot IPN hoac mot lan thu tien
     *         mat da chot no truoc). Bo qua KHONG phai that bai — {@link OverdueJob} chi dem true
     *         vao so "danh dau thanh cong".
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    boolean markOneOverdue(Invoice inv) {
        // Doc lai CO KHOA truoc khi quyet dinh, thay vi tin anh chup cua vong quet
        // findByStatusAndDueDateBefore (khong khoa, nam ngoai transaction nay). Khong doc lai thi
        // day la doc-roi-ghi: mot IPN hoac recordManual vua chot PAID xen vao giua luc quet va luc
        // ghi, invoices.save(inv) phat ra mot UPDATE ... WHERE id mu va dap OVERDUE len hoa don vua
        // PAID — tien da nhan van nam trong bang payment nhung hoa don hien "con no". Cung ho voi
        // khe C1/(k)/I8 da bit o releaseInvoiceFromProcessing, InvoiceService.update va PaymentService.reserveOrder;
        // day la duong thu ba, dong cuoi cung.
        Invoice current = invoices.findByIdForUpdate(inv.getId()).orElse(null);
        if (current == null || !"UNPAID".equals(current.getStatus())) return false;
        current.setStatus("OVERDUE");
        invoices.save(current);
        outbox.record(BillingEvent.overdue(current));
        return true;
    }
}
