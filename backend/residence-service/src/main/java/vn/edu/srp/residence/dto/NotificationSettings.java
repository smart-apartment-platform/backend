package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotNull;

/** P1 #2: cai dat nhan thong bao cua cu dan dang dang nhap. */
public record NotificationSettings(@NotNull(message = "emailEnabled la bat buoc") Boolean emailEnabled) {
}
