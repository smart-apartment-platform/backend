package vn.edu.srp.residence.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record HouseholdResponse(
    UUID id,
    String apartment,
    String headName,
    LocalDate moveInDate,
    String status,
    List<HouseholdMemberDto> members
) {}
