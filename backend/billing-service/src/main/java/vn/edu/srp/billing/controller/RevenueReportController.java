package vn.edu.srp.billing.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.billing.service.RevenueExcelExporter;
import vn.edu.srp.billing.service.RevenueReportService;

/** Xuat bao cao thu phi Excel (P0-5). Chi ADMIN/MANAGER — kiem trong RevenueReportService. */
@RestController
public class RevenueReportController {

    static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final RevenueReportService service;
    private final RevenueExcelExporter exporter;

    RevenueReportController(RevenueReportService service, RevenueExcelExporter exporter) {
        this.service = service; this.exporter = exporter;
    }

    @GetMapping("/reports/revenue.xlsx")
    ResponseEntity<byte[]> revenue(@RequestHeader("X-Roles") String roles,
                                   @RequestParam(required = false) String from,
                                   @RequestParam(required = false) String to) {
        RevenueReportService.BaoCao bc = service.baoCao(roles, from, to);
        String ten = "bao-cao-thu-phi_" + bc.from() + "_" + bc.to() + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(ten).build().toString())
                .body(exporter.xuat(bc));
    }
}
