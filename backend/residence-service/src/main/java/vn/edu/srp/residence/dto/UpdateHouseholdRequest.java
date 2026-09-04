package vn.edu.srp.residence.dto;

import java.time.LocalDate;
import java.util.List;

public record UpdateHouseholdRequest(
    String apartment,
    String headName,
    LocalDate moveInDate,
    String status,
    List<HouseholdMemberDto> members
) {}
