package vn.edu.srp.residence.dto;

import java.time.LocalDate;

public record HouseholdMemberDto(
    String id,
    String name,
    String relation,
    LocalDate dob,
    String phone,
    String job
) {}
