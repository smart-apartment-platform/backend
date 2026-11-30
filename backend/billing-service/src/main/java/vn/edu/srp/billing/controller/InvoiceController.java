package vn.edu.srp.billing.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.web.PageResponse;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.service.InvoiceService;

/** Hoa don. Gateway KHONG chan ghi cho billing/** — chan ADMIN/MANAGER o day qua X-Roles. */
@RestController
@RequestMapping("/invoices")
public class InvoiceController {

    private final InvoiceService service;
    InvoiceController(InvoiceService service) { this.service = service; }

    @GetMapping
    PageResponse<InvoiceResponse> list(@RequestHeader("X-Roles") String roles,
                                @RequestParam(required = false) String status,
                                @RequestParam(required = false) String apartmentCode,
                                @RequestParam(required = false) String period,
                                @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size) {
        return service.list(roles, status == null ? null : java.util.Arrays.asList(status.split(",")),
                apartmentCode, period, page, size);
    }

    @GetMapping("/summary")
    RevenueSummaryResponse summary(@RequestHeader("X-Roles") String roles,
                                   @RequestParam(required = false) String period) {
        return service.revenueSummary(roles, period);
    }

    @GetMapping("/{id}")
    InvoiceResponse get(@RequestHeader("X-Roles") String roles, @PathVariable UUID id) {
        return service.get(roles, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InvoiceResponse create(@RequestHeader("X-Roles") String roles, @Valid @RequestBody CreateInvoiceRequest req) {
        requireAdminAccess(roles);
        return service.create(req);
    }

    @PatchMapping("/{id}")
    InvoiceResponse update(@RequestHeader("X-Roles") String roles, @PathVariable UUID id,
                           @Valid @RequestBody UpdateInvoiceRequest req) {
        requireAdminAccess(roles);
        return service.update(id, req);
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    GenerateResponse generate(@RequestHeader("X-Roles") String roles,
                              @Valid @RequestBody GenerateRequest req) {
        requireAdminAccess(roles);
        return service.generate(req);
    }

    // Gateway cho RESIDENT vao billing/** ca ghi lan doc; chan ghi phai o tang dich vu.
    static void requireAdminAccess(String roles) {
        if (!isAdmin(roles)) throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen ghi hoa don");
    }

    /** Cung phep doc vai tro nhu requireAdminAccess, nhung tra ve thay vi nem: co duong (confirm thanh toan)
     *  ma cu dan KHONG bi chan, chi doi sang nhanh kiem quyen so huu. */
    public static boolean isAdmin(String roles) {
        return roles != null && java.util.Arrays.stream(roles.split(","))
                .map(String::trim).anyMatch(r -> r.equals("ADMIN") || r.equals("MANAGER"));
    }
}
