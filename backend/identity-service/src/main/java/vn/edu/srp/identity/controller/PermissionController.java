package vn.edu.srp.identity.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.identity.dto.PermissionInfo;
import vn.edu.srp.identity.dto.UpdatePermissionsRequest;
import vn.edu.srp.identity.dto.UserPermissionsResponse;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.identity.service.PermissionService;

/**
 * Phan quyen chi tiet. Qua gateway: {@code /api/v1/identity/permissions} va
 * {@code /api/v1/identity/users/{id}/permissions} — nam duoi luat /identity/** chi ADMIN.
 */
@RestController
public class PermissionController {

    private final PermissionService service;

    PermissionController(PermissionService service) {
        this.service = service;
    }

    @GetMapping("/permissions")
    List<PermissionInfo> catalog() {
        return service.catalog();
    }

    @GetMapping("/users/{id}/permissions")
    UserPermissionsResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    /** {@code X-User-Id} (gateway ghi) luu vao granted_by. */
    @PutMapping("/users/{id}/permissions")
    UserPermissionsResponse replace(@PathVariable UUID id,
                                    @Valid @RequestBody UpdatePermissionsRequest req,
                                    @RequestHeader("X-User-Id") UUID callerId) {
        return service.replace(id, req.permissions(), callerId);
    }
}
