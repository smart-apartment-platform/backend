package vn.edu.srp.billing.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.billing.dto.ImportResult;
import vn.edu.srp.billing.service.MeterReadingService;

/** Mau va nhap chi so dien nuoc tu Excel (#5) — ADMIN/MANAGER qua X-Roles. */
@RestController
@RequestMapping("/meter-readings")
public class MeterReadingController {

    private final MeterReadingService service;
    MeterReadingController(MeterReadingService service) { this.service = service; }

    @GetMapping("/import-template.xlsx")
    ResponseEntity<byte[]> template(@RequestHeader("X-Roles") String roles, @RequestParam String period) {
        InvoiceController.requireAdminAccess(roles);
        byte[] body = service.template(period);
        return ResponseEntity.ok()
                .contentType(RevenueReportController.XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("mau-chi-so-dien-nuoc_" + period + ".xlsx").build().toString())
                .body(body);
    }

    @PostMapping(value = "/import", consumes = "multipart/form-data")
    ImportResult importReadings(@RequestHeader("X-Roles") String roles, @RequestParam String period,
                                @RequestParam(defaultValue = "false") boolean dryRun,
                                @RequestParam(value = "file", required = false) MultipartFile file) {
        InvoiceController.requireAdminAccess(roles);
        return service.importReadings(period, file, dryRun);
    }
}
