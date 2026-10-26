package vn.edu.srp.identity.dto;

import java.util.List;
import java.util.UUID;

/** Quyen bo sung cua mot user; {@code permissions} chi gom quyen con hieu luc voi vai tro hien tai. */
public record UserPermissionsResponse(UUID userId, List<String> roles, List<String> permissions) {
}
