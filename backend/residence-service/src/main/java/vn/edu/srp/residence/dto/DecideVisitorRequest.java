package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Than PATCH /visitors/{id}/decision (spec 2026-10-02 muc 5.1).
 *
 * @param decision DUYET | TU_CHOI
 * @param reason   bat buoc khi TU_CHOI
 * @param note     bat buoc khi SECURITY quyet dinh thay cu dan ("da goi chi Lan 0905...").
 *                 Toi da 400: ghep vao ghi_chu luc tao (<= 500) phai vua VARCHAR(1000).
 */
public record DecideVisitorRequest(
        @NotBlank String decision,
        @Size(max = 500) String reason,
        @Size(max = 400) String note) {
}
