package vn.edu.srp.residence.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.ZoneId;
import vn.edu.srp.residence.service.ApartmentExcelService;
import vn.edu.srp.residence.dto.ImportResult;
import vn.edu.srp.residence.service.ResidentExcelService;

/**
 * P1 #5: nhap/xuat Excel can ho va cu dan. Qua gateway: /api/v1/residence/{apartments|residents}/...
 * Gateway cho RESIDENT GET /residence/** nen quyen ADMIN/MANAGER kiem lai theo X-Roles trong service.
 */
@RestController
class ResidenceExcelController {

    static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ApartmentExcelService apartments;
    private final ResidentExcelService residents;

    ResidenceExcelController(ApartmentExcelService apartments, ResidentExcelService residents) {
        this.apartments = apartments;
        this.residents = residents;
    }

    @GetMapping("/apartments/export.xlsx")
    ResponseEntity<byte[]> exportApartments(@RequestHeader(value = "X-Roles", required = false) String roles) {
        return file(apartments.export(roles), "can-ho_" + today() + ".xlsx");
    }

    @GetMapping("/apartments/import-template.xlsx")
    ResponseEntity<byte[]> apartmentTemplate(@RequestHeader(value = "X-Roles", required = false) String roles) {
        return file(apartments.template(roles), "mau-nhap-can-ho.xlsx");
    }

    @PostMapping(value = "/apartments/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ImportResult importApartments(@RequestHeader(value = "X-Roles", required = false) String roles,
                                  @RequestPart("file") MultipartFile file,
                                  @RequestParam(defaultValue = "false") boolean dryRun) {
        return apartments.importFile(roles, file, dryRun);
    }

    @GetMapping("/residents/export.xlsx")
    ResponseEntity<byte[]> exportResidents(@RequestHeader(value = "X-Roles", required = false) String roles) {
        return file(residents.export(roles), "cu-dan_" + today() + ".xlsx");
    }

    @GetMapping("/residents/import-template.xlsx")
    ResponseEntity<byte[]> residentTemplate(@RequestHeader(value = "X-Roles", required = false) String roles) {
        return file(residents.template(roles), "mau-nhap-cu-dan.xlsx");
    }

    @PostMapping(value = "/residents/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ImportResult importResidents(@RequestHeader(value = "X-Roles", required = false) String roles,
                                 @RequestPart("file") MultipartFile file,
                                 @RequestParam(defaultValue = "false") boolean dryRun) {
        return residents.importFile(roles, file, dryRun);
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();
    }

    private static ResponseEntity<byte[]> file(byte[] body, String name) {
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(body);
    }
}
