package vn.edu.srp.billing;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.GiaoDichResponse;
import vn.edu.srp.billing.dto.HoaDonCuaToiResponse;
import vn.edu.srp.billing.dto.InvoiceResponse;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.common.web.PageResponse;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Duong danh cho cu dan. Tien to /toi la CO Y: viec loc theo can ho nam trong chinh
 * duong dan, khong the quen goi ham loc nhu khi noi quyen tren endpoint quan tri.
 * X-User-Id do gateway ghi tu JWT (JwtClaimsRelayFilter xoa header client tu gui).
 */
@RestController
public class CuDanBillingController {

    private final InvoiceService service;
    private final CuDanPaymentService thanhToan;

    CuDanBillingController(InvoiceService service, CuDanPaymentService thanhToan) {
        this.service = service; this.thanhToan = thanhToan;
    }

    @GetMapping("/invoices/toi")
    HoaDonCuaToiResponse danhSach(@RequestHeader("X-User-Id") String userId,
                                  @RequestParam(required = false) String period,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return service.hoaDonCuaToi(userId, period, status, page, size);
    }

    @GetMapping("/invoices/toi/{id}")
    InvoiceResponse chiTiet(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return service.hoaDonCuaToiChiTiet(userId, id);
    }

    /**
     * Cay 3.2. Idempotency-Key la {@code required = false} o tang HTTP de thieu header ra 400 cua
     * ta ("thieu hoac sai header Idempotency-Key") thay vi 400 tho cua Spring — client can biet
     * PHAI gui gi, va thong diep cua Spring khong noi dieu do.
     */
    @PostMapping("/invoices/toi/{id}/pay/momo")
    PayResponse traTien(@RequestHeader("X-User-Id") String userId,
                        @RequestHeader(value = "Idempotency-Key", required = false) String idemKey,
                        @PathVariable UUID id) {
        return thanhToan.traTienCuaToi(userId, id, idemKey);
    }

    /** Cay 3.3. from/to la ngay lich (yyyy-MM-dd); to duoc tinh HET ngay do. */
    @GetMapping("/payments/toi")
    PageResponse<GiaoDichResponse> lichSu(@RequestHeader("X-User-Id") String userId,
                                   @RequestParam(required = false)
                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false)
                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) Integer page,
                                   @RequestParam(required = false) Integer size) {
        return thanhToan.lichSuCuaToi(userId, from, to, page, size);
    }

    @GetMapping("/payments/toi/{id}")
    GiaoDichResponse chiTietGiaoDich(@RequestHeader("X-User-Id") String userId,
                                     @PathVariable UUID id) {
        return thanhToan.chiTietCuaToi(userId, id);
    }
}
