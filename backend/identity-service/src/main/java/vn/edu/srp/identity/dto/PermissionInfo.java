package vn.edu.srp.identity.dto;

import java.util.List;

/** Mot muc trong danh muc quyen ({@code GET /permissions}). */
public record PermissionInfo(String code, String label, String description, List<String> grantableTo) {
}
