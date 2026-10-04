package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Ngày bắt đầu ghi nhận cư trú trong sổ tạm trú của tòa nhà. */
public record RegisterTemporaryResidenceRequest(
        @NotNull LocalDate moveInDate
) {}
