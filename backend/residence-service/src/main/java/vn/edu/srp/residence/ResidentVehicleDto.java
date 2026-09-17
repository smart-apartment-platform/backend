package vn.edu.srp.residence;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

final class ResidentVehicleDto {
    private ResidentVehicleDto() {}
    record CreateRequest(@NotBlank String vehicleType, String brand, String color, String licensePlate,
                         String licensePlateColor) {
        CreateRequest(String vehicleType, String brand, String licensePlate) {
            this(vehicleType, brand, null, licensePlate, null);
        }
    }
}
