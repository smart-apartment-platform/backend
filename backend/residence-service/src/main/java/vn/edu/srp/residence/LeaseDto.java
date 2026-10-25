package vn.edu.srp.residence;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

final class LeaseDto {
    private LeaseDto() {}

    record Lease(UUID id, String apartmentCode, UUID tenantResidentId, String tenantName, String tenantPhone,
                 LocalDate startDate, LocalDate endDate, long monthlyRent, long deposit, String status,
                 LocalDate terminatedAt, String note, long daysLeft, boolean expiringSoon) {}

    /** Dung chung cho POST va PUT. deposit null = 0. */
    record Upsert(@NotBlank @Size(max = 20) String apartmentCode, UUID tenantResidentId,
                  @NotBlank @Size(max = 120) String tenantName, @Size(max = 20) String tenantPhone,
                  @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                  @NotNull @PositiveOrZero Long monthlyRent, @PositiveOrZero Long deposit,
                  @Size(max = 2000) String note) {}

    record Terminate(@NotNull LocalDate terminatedAt, @Size(max = 1000) String note) {}
}
