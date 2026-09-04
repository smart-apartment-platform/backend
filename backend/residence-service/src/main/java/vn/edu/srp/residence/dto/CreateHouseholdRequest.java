package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

public record CreateHouseholdRequest(
    @NotBlank String apartment,
    @NotBlank String headName,
    @NotNull LocalDate moveInDate,
    @NotBlank String status,
    List<HouseholdMemberDto> members
) {}
