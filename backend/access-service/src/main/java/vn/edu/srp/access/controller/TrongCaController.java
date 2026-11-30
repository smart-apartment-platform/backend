package vn.edu.srp.access.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import vn.edu.srp.access.service.TrongCaService;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Q5. /internal/** chi gateway goi thang toi access-service (qua gateway la /api/v1/access/internal/**
 * = denyAll). /security/patrol/me/trong-ca cho giao dien bao ve hien banner "chi xem".
 */
@RestController
public class TrongCaController {

    private final TrongCaService service;

    TrongCaController(TrongCaService service) {
        this.service = service;
    }

    @GetMapping("/internal/patrol/trong-ca/{userId}")
    TuanTraDto.TrongCa noiBo(@PathVariable UUID userId) {
        return service.kiem(userId);
    }

    @GetMapping("/security/patrol/me/trong-ca")
    TuanTraDto.TrongCa cuaToi(@RequestHeader("X-User-Id") UUID userId) {
        return service.kiem(userId);
    }
}
