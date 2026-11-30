package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class MaintenanceScheduleDto {
    private MaintenanceScheduleDto() {}

    public record Create(@NotBlank String loai, @NotBlank @Size(max = 200) String tieuDe, @Size(max = 2000) String noiDung,
                  @NotNull Instant batDau, @NotNull Instant ketThuc, @NotBlank String phamVi,
                  @Size(max = 10) String toa, @Size(max = 20) String apartmentCode) {}

    public record Schedule(UUID id, String loai, String tieuDe, String noiDung, Instant batDau, Instant ketThuc,
                    String phamVi, String toa, String apartmentCode, Instant taoLuc, Instant huyLuc) {}
}
