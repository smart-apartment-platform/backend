package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.residence.dto.NotificationSettings;

import java.util.UUID;
import vn.edu.srp.residence.service.ResidentService;

/**
 * P1 #2: cu dan tu bat/tat nhan ban sao thong bao qua email. Qua gateway:
 * {@code /api/v1/residence/resident/notification-settings} (luat /residence/resident/** cho RESIDENT).
 * Ban ghi lay theo X-User-Id — cu dan chi doi duoc cai dat cua chinh minh.
 */
@RestController
@RequestMapping("/resident")
class NotificationSettingsController {

    private final ResidentService residents;

    NotificationSettingsController(ResidentService residents) { this.residents = residents; }

    @GetMapping("/notification-settings")
    NotificationSettings get(@RequestHeader("X-User-Id") UUID userId) {
        return residents.notificationSettings(userId);
    }

    @PutMapping("/notification-settings")
    NotificationSettings put(@RequestHeader("X-User-Id") UUID userId, @Valid @RequestBody NotificationSettings req) {
        return residents.updateNotificationSettings(userId, req.emailEnabled());
    }
}
