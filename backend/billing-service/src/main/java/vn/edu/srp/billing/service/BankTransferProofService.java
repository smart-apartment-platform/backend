package vn.edu.srp.billing.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferProof;
import vn.edu.srp.billing.repository.BankTransferProofRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.controller.InvoiceController;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

@Service
public class BankTransferProofService {
    private final BankTransferProofRepository proofs;
    private final PaymentRepository payments;
    private final InvoiceRepository invoices;
    private final ResidentService residents;

    BankTransferProofService(BankTransferProofRepository proofs, PaymentRepository payments,
                             InvoiceRepository invoices, ResidentService residents) {
        this.proofs = proofs; this.payments = payments; this.invoices = invoices; this.residents = residents;
    }

    @Transactional
    public void upload(UUID userId, UUID paymentId, MultipartFile file) {
        // Same lock order as reviewBankTransfer: a review cannot race an evidence replacement.
        Payment p = payments.findByIdForUpdate(paymentId).orElseThrow(BankTransferProofService::notFound);
        requireTransfer(p);
        requireOwner(userId, p);
        if (!"PENDING".equals(p.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "Yêu cầu đã xử lý, không được đổi minh chứng.");
        if (file == null || file.isEmpty() || file.getSize() > 5L * 1024 * 1024) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Ảnh minh chứng phải có dữ liệu và không quá 5 MB.");
        }
        try {
            byte[] bytes = file.getBytes();
            String type = imageType(bytes);
            proofs.save(new BankTransferProof(paymentId, userId, type, bytes));
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Không đọc được ảnh minh chứng.");
        }
    }

    @Transactional(readOnly = true)
    public BankTransferProof read(UUID userId, String roles, UUID paymentId) {
        Payment p = payments.findById(paymentId).orElseThrow(BankTransferProofService::notFound);
        requireTransfer(p);
        if (!InvoiceController.isAdmin(roles)) requireOwner(userId, p);
        return proofs.findById(paymentId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Chưa có ảnh minh chứng cho yêu cầu này."));
    }

    private void requireOwner(UUID userId, Payment p) {
        String apartment = residents.myApartment(userId.toString());
        Invoice invoice = invoices.findById(p.getInvoiceId()).orElseThrow(BankTransferProofService::notFound);
        if (!apartment.equals(invoice.getApartmentCode())) throw notFound();
    }

    private static void requireTransfer(Payment p) {
        if (!"BANK_TRANSFER".equals(p.getMethod())) throw notFound();
    }

    private static ApiException notFound() { return new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu chuyển khoản."); }

    private static String imageType(byte[] bytes) throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("invalid image");
            var reader = readers.next();
            try {
                reader.setInput(input);
                String format = reader.getFormatName();
                if (!"JPEG".equalsIgnoreCase(format) && !"PNG".equalsIgnoreCase(format)) throw new IOException("unsupported image");
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 25_000_000) throw new IOException("image too large");
                reader.read(0); // Verify the complete image, not only its MIME or magic bytes.
                return "PNG".equalsIgnoreCase(format) ? "image/png" : "image/jpeg";
            } finally { reader.dispose(); }
        }
    }
}
