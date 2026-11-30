package vn.edu.srp.billing.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Nhac sap han cho MOT hoa don trong giao dich rieng (cung ly do tach bean nhu
 * {@link OverdueInvoiceProcessor}): ghi outbox invoice.due_soon va dat co due_soon_notified_at
 * cung mot lan commit, nen hoa don khong bao gio bi nhac hai lan hay mat nhac.
 */
@Component
class DueSoonInvoiceProcessor {

    private final InvoiceRepository invoices;
    private final OutboxRecorder outbox;

    DueSoonInvoiceProcessor(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices; this.outbox = outbox;
    }

    /** @return true neu da nhac; false neu doc lai CO KHOA thay khong con UNPAID hoac da nhac. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    boolean remindOne(Invoice inv) {
        Invoice current = invoices.findByIdForUpdate(inv.getId()).orElse(null);
        if (current == null || !"UNPAID".equals(current.getStatus()) || current.getDueSoonNotifiedAt() != null) {
            return false;
        }
        current.setDueSoonNotifiedAt(Instant.now());
        invoices.save(current);
        outbox.record(BillingEvent.dueSoon(current));
        return true;
    }
}
