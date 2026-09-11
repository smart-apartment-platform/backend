package vn.edu.srp.residence;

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
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.util.UUID;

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
    VisitorResponse dangKy(@RequestHeader("X-Roles") String vaiTro,
                           @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                           @Valid @RequestBody CreateVisitorRequest req) {
        return visitorService.dangKy(req, vaiTro, userId);
    }

    @PatchMapping("/{id}/huy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void huy(@PathVariable UUID id,
             @RequestHeader("X-Roles") String vaiTro,
             @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        visitorService.huy(id, vaiTro, userId);
    }

    @GetMapping("/toi")
    PageResponse<VisitorResponse> cuaToi(@RequestHeader("X-Roles") String vaiTro,
                                  @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return visitorService.cuaToi(vaiTro, userId, page, size);
    }

    @GetMapping
    PageResponse<VisitorResponse> list(@RequestHeader("X-Roles") String vaiTro,
                                @RequestParam(required = false) String apartmentCode,
                                @RequestParam(required = false) String trangThai,
                                @RequestParam(required = false) Instant tu,
                                @RequestParam(required = false) Instant den,
                                @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size) {
        return visitorService.tatCa(vaiTro, apartmentCode, trangThai, tu, den, page, size);
    }
}
