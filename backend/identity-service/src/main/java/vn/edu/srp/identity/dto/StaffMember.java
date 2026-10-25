package vn.edu.srp.identity.dto;

import java.util.List;
import java.util.UUID;

/** Mot nhan vien (MANAGER/SECURITY) de ban quan ly chon khi phan cong viec (P0-1b). */
public record StaffMember(UUID id, String username, String fullName, List<String> roles) {
}
