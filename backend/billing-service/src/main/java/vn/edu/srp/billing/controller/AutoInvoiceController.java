package vn.edu.srp.billing.controller;

import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.AutoRunResponse;

import java.util.List;
import vn.edu.srp.billing.service.AutoInvoiceService;

/** Tu tao hoa don hang thang (#4) — ADMIN/MANAGER, kiem X-Roles nhu InvoiceController. */
@RestController
@RequestMapping("/invoices/auto-runs")
public class AutoInvoiceController {

    private final AutoInvoiceService service;
    AutoInvoiceController(AutoInvoiceService service) { this.service = service; }

    @GetMapping
    List<AutoRunResponse> list(@RequestHeader("X-Roles") String roles) {
        InvoiceController.requireAdminAccess(roles);
        return service.recentRuns();
    }

    @PostMapping("/run-now")
    AutoRunResponse runNow(@RequestHeader("X-Roles") String roles) {
        InvoiceController.requireAdminAccess(roles);
        return service.runNow();
    }
}
