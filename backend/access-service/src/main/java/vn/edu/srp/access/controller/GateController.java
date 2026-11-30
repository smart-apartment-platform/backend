package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.access.dto.GateScanRequest;
import vn.edu.srp.access.dto.InsideVisitor;
import vn.edu.srp.access.dto.ScanResult;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.service.ScanService;

/**
 * Cong khach (spec 2026-10-02 muc 5.2). Dat duoi /security nhu cac endpoint bao ve khac; qua
 * gateway la /api/v1/access/security/gate/** (StripPrefix=3), chi SECURITY goi duoc.
 * Tu choi KHONG phai loi HTTP: luon 200 kem ScanResult de man hinh hien ly do.
 */
@RestController
@RequestMapping("/security/gate")
public class GateController {

    private final ScanService scanService;

    GateController(ScanService scanService) {
        this.scanService = scanService;
    }

    @PostMapping("/scan")
    ScanResult scan(@RequestHeader("X-User-Id") UUID guardId, @Valid @RequestBody GateScanRequest req) {
        return scanService.scan(req.code(), req.direction(), req.gate(), guardId);
    }

    @GetMapping("/inside")
    List<InsideVisitor> inside() {
        return scanService.inside();
    }
}
