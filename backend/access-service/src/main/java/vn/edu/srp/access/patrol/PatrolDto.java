package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** Request/response cua API quan tri tuan tra. dangDung trong request chi dung khi PUT (null = giu nguyen). */
public final class PatrolDto {
    private PatrolDto() { }

    public record KhuVucRequest(@NotBlank @Size(max = 100) String ten,
                                @Size(max = 500) String moTa,
                                Boolean dangDung) { }

    public record KhuVucResponse(UUID id, String ten, String moTa, boolean dangDung, long soDiem) { }

    public record DiemRequest(@NotBlank @Size(max = 150) String ten,
                              @Size(max = 500) String huongDan,
                              @NotNull @Min(0) Integer thuTu,
                              Boolean dangDung) { }

    public record DiemResponse(UUID id, UUID khuVucId, String ten, String huongDan, int thuTu, boolean dangDung) { }

    public record CaTrucRequest(@NotBlank @Size(max = 50) String ten,
                                @NotNull LocalTime gioBatDau,
                                @NotNull LocalTime gioKetThuc,
                                Boolean dangDung) { }

    public record CaTrucResponse(UUID id, String ten, LocalTime gioBatDau, LocalTime gioKetThuc,
                                 boolean quaDem, boolean dangDung) { }

    public record PhanCongRequest(@NotNull LocalDate ngay,
                                  @NotNull UUID caTrucId,
                                  @NotNull UUID khuVucId,
                                  @NotNull UUID baoVeId,
                                  @NotBlank @Size(max = 150) String baoVeTen) { }

    public record PhanCongResponse(UUID id, LocalDate ngay, UUID caTrucId, String caTrucTen,
                                   UUID khuVucId, String khuVucTen, UUID baoVeId, String baoVeTen) { }
}
