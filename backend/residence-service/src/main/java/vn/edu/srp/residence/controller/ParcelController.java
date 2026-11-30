package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelRecipientResponse;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.service.ParcelService;

/**
 * Don hang ship (spec 2026-10-04 muc 4). Ai duoc lam gi do ParcelService kiem theo
 * {@code X-Roles}; {@code X-User-Id} khong bat buoc o tang nay de service tra 400 ro nghia.
 */
@RestController
@RequestMapping("/parcels")
public class ParcelController {

    private final ParcelService parcelService;

    ParcelController(ParcelService parcelService) {
        this.parcelService = parcelService;
    }

    @GetMapping("/recipients")
    List<ParcelRecipientResponse> recipients(@RequestHeader("X-Roles") String role,
                                             @RequestParam(required = false) String query) {
        return parcelService.recipients(query, role);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ParcelResponse create(@RequestHeader("X-Roles") String role,
                          @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                          @Valid @RequestBody CreateParcelRequest req) {
        return parcelService.create(req, role, userId);
    }

    /** {@code status} nhan nhieu gia tri: {@code ?status=WAITING,REQUESTED}. */
    @GetMapping
    PageResponse<ParcelResponse> list(@RequestHeader("X-Roles") String role,
                                      @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                      @RequestParam(required = false) List<String> status,
                                      @RequestParam(required = false) String query,
                                      @RequestParam(required = false) Integer page,
                                      @RequestParam(required = false) Integer size) {
        return parcelService.list(role, userId, status, query, page, size);
    }

    @PostMapping("/{id}/request-pickup")
    ParcelResponse requestPickup(@PathVariable UUID id,
                                 @RequestHeader("X-Roles") String role,
                                 @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.requestPickup(id, role, userId);
    }

    @PostMapping("/{id}/hand-over")
    ParcelResponse handOver(@PathVariable UUID id,
                            @RequestHeader("X-Roles") String role,
                            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.handOver(id, role, userId);
    }

    @PostMapping("/{id}/cancel")
    ParcelResponse cancel(@PathVariable UUID id,
                          @RequestHeader("X-Roles") String role,
                          @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.cancel(id, role, userId);
    }
}
