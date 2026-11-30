package vn.edu.srp.identity.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.identity.dto.StaffMember;

import java.util.List;
import vn.edu.srp.identity.service.UserService;

/**
 * Danh sach nhan vien de phan cong (P0-1b). Qua gateway: {@code GET /api/v1/identity/staff},
 * luat GET rieng cho ADMIN/MANAGER dat TRUOC luat /identity/** (chi ADMIN).
 */
@RestController
public class StaffController {

    private final UserService userService;

    StaffController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/staff")
    List<StaffMember> list() {
        return userService.listStaff();
    }
}
