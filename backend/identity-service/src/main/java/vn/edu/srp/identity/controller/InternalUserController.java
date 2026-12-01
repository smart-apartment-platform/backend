package vn.edu.srp.identity.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.identity.dto.TaiKhoanCuDanResponse;
import vn.edu.srp.identity.dto.TaoTaiKhoanCuDanRequest;
import vn.edu.srp.identity.service.UserService;

/**
 * residence-service goi truc tiep (khong qua gateway) khi ban quan ly tao tai khoan cho ho so
 * cu dan. Gateway chan toan bo /identity/internal/**: neu de lot ra ngoai thi bat ky ai goi
 * duoc cung tu tao tai khoan RESIDENT ma khong can ma moi.
 */
@RestController
@RequestMapping("/internal/users")
public class InternalUserController {

    private final UserService userService;

    InternalUserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/resident")
    @ResponseStatus(HttpStatus.CREATED)
    TaiKhoanCuDanResponse taoTaiKhoanCuDan(@Valid @RequestBody TaoTaiKhoanCuDanRequest req) {
        return userService.taoTaiKhoanCuDan(req);
    }
}
