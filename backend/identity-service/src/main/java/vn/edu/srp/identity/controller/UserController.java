package vn.edu.srp.identity.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.identity.dto.AiQuotaRequest;
import vn.edu.srp.identity.dto.CreateUserRequest;
import vn.edu.srp.identity.dto.UpdateUserRequest;
import vn.edu.srp.identity.dto.UserResponse;

import java.util.UUID;
import vn.edu.srp.identity.service.UserService;

/**
 * Quan tri tai khoan — man hinh "Quan ly tai khoan" cua frontend goi vao day.
 *
 * <p>Duong dan noi bo la {@code /users}; qua gateway thanh
 * {@code /api/v1/identity/users} va rot vao luat {@code hasRole("ADMIN")} da co san,
 * nen khong phai them luat moi o gateway.
 *
 * <p>{@code X-User-Id} do gateway ghi (va gateway luon XOA header nay neu client tu gui),
 * dung de chan quan tri vien tu khoa hoac tu xoa chinh minh.
 */
@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;

    UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    PageResponse<UserResponse> list(@RequestParam(required = false) Integer page,
                             @RequestParam(required = false) Integer size) {
        return userService.list(page, size);
    }

    @GetMapping("/{id}")
    UserResponse get(@PathVariable UUID id) {
        return userService.get(id);
    }

    @PostMapping("/{id}/ai/lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void lockAi(@PathVariable UUID id) {
        userService.setAiEnabled(id, false);
    }

    @PostMapping("/{id}/ai/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlockAi(@PathVariable UUID id) {
        userService.setAiEnabled(id, true);
    }

    @PutMapping("/{id}/ai/quota")
    UserResponse setAiQuota(@PathVariable UUID id, @RequestBody AiQuotaRequest req) {
        return userService.setAiQuota(id, req);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse create(@Valid @RequestBody CreateUserRequest req) {
        return userService.create(req);
    }

    @PatchMapping("/{id}")
    UserResponse update(@PathVariable UUID id,
                        @Valid @RequestBody UpdateUserRequest req,
                        @RequestHeader("X-User-Id") UUID callerId) {
        return userService.update(id, req, callerId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID callerId) {
        userService.delete(id, callerId);
    }
}
