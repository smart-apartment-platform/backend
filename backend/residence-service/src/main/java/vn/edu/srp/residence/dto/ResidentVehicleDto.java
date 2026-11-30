package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public final class ResidentVehicleDto {
    private ResidentVehicleDto() {}
    public record CreateRequest(@NotBlank String vehicleType, String brand, String color, String licensePlate,
                         String licensePlateColor) {
        public CreateRequest(String vehicleType, String brand, String licensePlate) {
            this(vehicleType, brand, null, licensePlate, null);
        }
    }
}
