package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Tap quyen bo sung CUOI CUNG cua user — thay toan bo; danh sach rong = go het. */
public record UpdatePermissionsRequest(@NotNull List<String> permissions) {
}
