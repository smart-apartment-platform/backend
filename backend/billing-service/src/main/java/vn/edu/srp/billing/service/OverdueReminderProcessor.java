package vn.edu.srp.billing.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Nhac lai qua han cho MOT hoa don trong giao dich rieng (cung ly do tach bean nhu
 * {@link OverdueInvoiceProcessor}): ghi outbox invoice.overdue_reminder va dat overdue_reminded_at
 * cung mot lan commit, nen hai instance chay trung khong nhac hai lan.
 */
@Component
class OverdueReminderProcessor {

    private final InvoiceRepository invoices;
    private final OutboxRecorder outbox;

    OverdueReminderProcessor(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices; this.outbox = outbox;
    }

    /** @return false neu doc lai CO KHOA thay khong con OVERDUE hoac chua toi luot nhac. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    boolean remindOne(UUID invoiceId, LocalDate dueBefore, Instant remindedBefore) {
        Invoice current = invoices.findByIdForUpdate(invoiceId).orElse(null);
        if (current == null || !"OVERDUE".equals(current.getStatus())) return false;
        boolean denLuot = current.getOverdueRemindedAt() == null
                ? current.getDueDate().isBefore(dueBefore)
                : current.getOverdueRemindedAt().isBefore(remindedBefore);
        if (!denLuot) return false;
        current.markOverdueReminded(Instant.now());
        invoices.save(current);
        outbox.record(BillingEvent.overdueReminder(current));
        return true;
    }
}
