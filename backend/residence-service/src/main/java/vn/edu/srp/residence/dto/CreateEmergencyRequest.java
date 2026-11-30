package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.edu.srp.residence.entity.EmergencyType;

/** Chi loai + ghi chu: can ho/vi tri server tu tra tu ho so cu dan (spec muc 4.1). */
public record CreateEmergencyRequest(@NotNull EmergencyType type, @Size(max = 500) String note) {}
