package vn.edu.srp.residence;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

final class ResidentVehicleDto {
    private ResidentVehicleDto() {}
    record CreateRequest(@NotBlank String vehicleType, String brand, @NotBlank String licensePlate) {}
}
