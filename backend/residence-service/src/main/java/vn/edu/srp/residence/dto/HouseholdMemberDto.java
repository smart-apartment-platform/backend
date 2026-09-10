package vn.edu.srp.residence.dto;

import java.time.LocalDate;

/**
 * Mot thanh vien ho gia dinh.
 *
 * <p>{@code isHead} va {@code relation} loai tru nhau: chu ho khong co quan he (khong ai
 * co quan he voi chinh minh), thanh vien con lai bat buoc co. DB chot bang constraint
 * household_member_vai_tro_quan_he.
 */
public record HouseholdMemberDto(
    String id,
    String name,
    boolean isHead,
    String relation,
    LocalDate dob,
    String phone,
    String job
) {}
