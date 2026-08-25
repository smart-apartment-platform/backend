package vn.edu.srp.identity;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.identity.dto.LoginRequest;
import vn.edu.srp.identity.dto.MeResponse;
import vn.edu.srp.identity.dto.RefreshRequest;
import vn.edu.srp.identity.dto.RegisterRequest;
import vn.edu.srp.identity.dto.RegisterResponse;
import vn.edu.srp.identity.dto.TokenResponse;
import vn.edu.srp.identity.dto.UpdateMeRequest;

/** Duong dan o day la duong dan noi bo; qua gateway se co tien to /api/identity. */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    RegisterResponse register(@Valid @RequestBody RegisterRequest req) {
        return authService.register(req);
    }

    @PostMapping("/login")
    TokenResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req);
    }

    @PostMapping("/refresh")
    TokenResponse refresh(@Valid @RequestBody RefreshRequest req) {
        return authService.refresh(req);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshRequest req,
                @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        authService.logout(req, authorization);
    }

    // Muc 9.1: doc claims tu header do gateway chuyen xuong, khong tu verify JWT.
    @GetMapping("/me")
    MeResponse me(@RequestHeader("X-User-Id") String userId,
                  @RequestHeader("X-Roles") String roles) {
        return authService.me(userId, roles);
    }

    /** Tu sua ho so cua chinh minh. Id lay tu header gateway ghi, KHONG lay tu body. */
    @PatchMapping("/me")
    MeResponse updateMe(@RequestHeader("X-User-Id") String userId,
                        @RequestHeader("X-Roles") String roles,
                        @Valid @RequestBody UpdateMeRequest req) {
        return authService.updateMe(userId, roles, req);
    }
}
