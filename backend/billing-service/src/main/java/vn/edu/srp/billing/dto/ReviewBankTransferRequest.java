package vn.edu.srp.billing.dto;

import jakarta.validation.constraints.NotNull;

public record ReviewBankTransferRequest(@NotNull Boolean approved) { }
