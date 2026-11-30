package vn.edu.srp.billing.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import vn.edu.srp.billing.service.InvoicePdfService;

/** Tai hoa don / bien nhan PDF. Duong /toi cho cu dan (loc theo can), duong thuong cho ADMIN/MANAGER. */
@RestController
public class InvoicePdfController {

    private final InvoicePdfService service;
    InvoicePdfController(InvoicePdfService service) { this.service = service; }

    @GetMapping("/invoices/toi/{id}/pdf")
    ResponseEntity<byte[]> myPdf(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return pdf(service.cuaToi(userId, id));
    }

    @GetMapping("/invoices/{id}/pdf")
    ResponseEntity<byte[]> adminPdf(@RequestHeader("X-Roles") String roles, @PathVariable UUID id) {
        return pdf(service.quanTri(roles, id));
    }

    private static ResponseEntity<byte[]> pdf(InvoicePdfService.PdfFile f) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(f.fileName()).build().toString())
                .body(f.content());
    }
}
