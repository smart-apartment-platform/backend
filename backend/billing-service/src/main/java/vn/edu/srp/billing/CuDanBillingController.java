package vn.edu.srp.billing;

import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.HoaDonCuaToiResponse;
import vn.edu.srp.billing.dto.InvoiceResponse;

import java.util.UUID;

/**
 * Duong danh cho cu dan. Tien to /toi la CO Y: viec loc theo can ho nam trong chinh
 * duong dan, khong the quen goi ham loc nhu khi noi quyen tren endpoint quan tri.
 * X-User-Id do gateway ghi tu JWT (JwtClaimsRelayFilter xoa header client tu gui).
 */
@RestController
@RequestMapping("/invoices/toi")
public class CuDanBillingController {

    private final InvoiceService service;

    CuDanBillingController(InvoiceService service) { this.service = service; }

    @GetMapping
    HoaDonCuaToiResponse danhSach(@RequestHeader("X-User-Id") String userId,
                                  @RequestParam(required = false) String period,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return service.hoaDonCuaToi(userId, period, status, page, size);
    }

    @GetMapping("/{id}")
    InvoiceResponse chiTiet(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return service.hoaDonCuaToiChiTiet(userId, id);
    }
}
