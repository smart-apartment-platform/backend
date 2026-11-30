package vn.edu.srp.access.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.access.service.PatrolExcelExporter;
import vn.edu.srp.access.service.PatrolReportService;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Bao cao tuan tra. Qua gateway la /api/v1/access/security/patrol/reports/** — GET cho ADMIN,
 * MANAGER, SECURITY. Pham vi theo X-Roles: ADMIN/MANAGER xem moi ca, con lai chi phan cong cua
 * chinh X-User-Id.
 */
@RestController
@RequestMapping("/security/patrol/reports")
public class PatrolReportController {

    static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PatrolReportService service;
    private final PatrolExcelExporter exporter;

    PatrolReportController(PatrolReportService service, PatrolExcelExporter exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping
    TuanTraDto.BaoCao report(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) UUID caTrucId,
                             @RequestParam(required = false) UUID khuVucId) {
        return service.baoCao(from, to, caTrucId, khuVucId, chiCuaToi(userId, roles));
    }

    @GetMapping("/export.xlsx")
    ResponseEntity<byte[]> export(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(required = false) UUID caTrucId,
                                  @RequestParam(required = false) UUID khuVucId) {
        byte[] file = exporter.xuat(service.baoCao(from, to, caTrucId, khuVucId, chiCuaToi(userId, roles)));
        String ten = "bao-cao-tuan-tra_" + from + "_" + to + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(ten).build().toString())
                .body(file);
    }

    /** null = khong loc theo bao ve (ADMIN/MANAGER). */
    static UUID chiCuaToi(UUID userId, String roles) {
        Set<String> r = Arrays.stream(roles.split(",")).map(String::trim).collect(Collectors.toSet());
        return r.contains("ADMIN") || r.contains("MANAGER") ? null : userId;
    }
}
