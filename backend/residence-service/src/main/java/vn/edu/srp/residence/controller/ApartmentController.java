package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.ApartmentResponse;
import vn.edu.srp.residence.dto.CreateApartmentRequest;
import vn.edu.srp.residence.dto.UpdateApartmentRequest;

import java.util.UUID;
import vn.edu.srp.residence.service.ApartmentService;

/**
 * Danh muc can ho.
 *
 * <p>Duong dan noi bo {@code /apartments}; qua gateway thanh
 * {@code /api/v1/residence/apartments} va rot vao luat da co san: GET cho
 * ADMIN/MANAGER/RESIDENT, ghi chi ADMIN/MANAGER.
 *
 * <p>Khac {@code /residents}, danh sach can ho KHONG chua du lieu ca nhan nhay cam (chi
 * co ma can, dien tich, phi, va ten nguoi dang o) nen khong can chan them o tang dich vu.
 */
@RestController
@RequestMapping("/apartments")
public class ApartmentController {

    private final ApartmentService apartmentService;

    ApartmentController(ApartmentService apartmentService) {
        this.apartmentService = apartmentService;
    }

    @GetMapping
    PageResponse<ApartmentResponse> list(@RequestHeader(value = "X-Roles", required = false) String roles,
                                  @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return apartmentService.list(roles, userId, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApartmentResponse create(@Valid @RequestBody CreateApartmentRequest req) {
        return apartmentService.create(req);
    }

    @PatchMapping("/{id}")
    ApartmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateApartmentRequest req) {
        return apartmentService.update(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        apartmentService.delete(id);
    }
}
