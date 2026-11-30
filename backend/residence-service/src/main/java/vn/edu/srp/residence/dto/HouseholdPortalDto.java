package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTO cua trang ho gia dinh phia cu dan (/resident/household). */
public final class HouseholdPortalDto {
    private HouseholdPortalDto() {}

    public record View(String apartmentCode, boolean laChuHo, List<Member> members) {}

    public record Member(UUID memberId, UUID residentId, String fullName, String relation, LocalDate dob,
                  boolean isHead, boolean laToi, boolean coTaiKhoan, int soAnhKhuonMat) {}

    public record Invite(String code, Instant expiresAt) {}

    public record AddMemberRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank String relation,
            @NotNull @PastOrPresent LocalDate dob,
            @NotBlank String gender,
            @Pattern(regexp = "^$|^\\d{9}$|^\\d{12}$", message = "CCCD phai co 12 chu so (hoac CMND 9 chu so)")
            String idCard,
            @Pattern(regexp = "^$|^0\\d{9}$", message = "so dien thoai phai gom 10 chu so va bat dau bang 0")
            String phone) {}
}
