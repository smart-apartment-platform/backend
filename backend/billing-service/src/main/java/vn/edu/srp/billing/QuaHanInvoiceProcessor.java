package vn.edu.srp.billing;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

/**
 * Danh dau OVERDUE cho MOT hoa don, trong giao dich rieng cua no (goi tu {@link QuaHanJob}).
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
class QuaHanInvoiceProcessor {

    private final InvoiceRepository invoices;
    private final OutboxRecorder outbox;

    QuaHanInvoiceProcessor(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices;
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void danhDauMotHoaDon(Invoice inv) {
        inv.setStatus("OVERDUE");
        invoices.save(inv);
        outbox.record(BillingEvent.overdue(inv));
    }
}
