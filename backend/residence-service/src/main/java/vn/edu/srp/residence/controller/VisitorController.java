package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.DecideVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.residence.service.VisitorService;

/**
 * Luot khach tham (spec muc 6.1).
 *
 * <p>Mot duong dan POST, hai duong xu ly: VisitorService tu re theo header {@code X-Roles},
 * KHONG theo than request (xem HouseholdController.list ve cach doc header nay).
 * {@code X-User-Id} khong bat buoc o day vi SECURITY/MANAGER tao khach vang lai khong gan
 * voi tai khoan cu dan nao.
 */
@RestController
@RequestMapping("/visitors")
public class VisitorController {

    private final VisitorService visitorService;

    VisitorController(VisitorService visitorService) {
        this.visitorService = visitorService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    VisitorResponse register(@RequestHeader("X-Roles") String role,
                           @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                           @Valid @RequestBody CreateVisitorRequest req) {
        return visitorService.register(req, role, userId);
    }

    @PatchMapping("/{id}/huy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id,
             @RequestHeader("X-Roles") String role,
             @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        visitorService.cancel(id, role, userId);
    }

    /** Spec 2026-10-02 muc 5.1 — ai duoc quyet dinh do VisitorService kiem theo bang 3.1. */
    @PatchMapping("/{id}/decision")
    VisitorResponse decide(@PathVariable UUID id,
                           @RequestHeader("X-Roles") String role,
                           @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                           @Valid @RequestBody DecideVisitorRequest req) {
        return visitorService.decide(id, req, role, userId);
    }

    @GetMapping("/toi")
    PageResponse<VisitorResponse> myVisits(@RequestHeader("X-Roles") String role,
                                  @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return visitorService.myVisits(role, userId, page, size);
    }

    @GetMapping
    PageResponse<VisitorResponse> list(@RequestHeader("X-Roles") String role,
                                @RequestParam(required = false) String apartmentCode,
                                @RequestParam(required = false) String status,
                                @RequestParam(required = false) String createdBy,
                                @RequestParam(required = false) Instant from,
                                @RequestParam(required = false) Instant to,
                                @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size) {
        return visitorService.findAll(role, apartmentCode, status, createdBy, from, to, page, size);
    }
}
