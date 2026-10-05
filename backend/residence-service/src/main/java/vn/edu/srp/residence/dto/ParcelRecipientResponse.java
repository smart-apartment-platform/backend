package vn.edu.srp.residence.dto;

import java.util.UUID;

/** Mot dong trong ket qua tim nguoi nhan cua bao ve. */
public record ParcelRecipientResponse(
        UUID residentId,
        String fullName,
        String phone,
        String apartmentCode,
        String block) {
}
