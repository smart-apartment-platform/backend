package vn.edu.srp.billing;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Chot duy nhat tra loi "can ho cua toi".
 *
 * <p>MOI duong /toi phai di qua day. Khong duoc noi quyen tren endpoint san co roi loc tay:
 * chi can mot lan quen goi ham loc la cu dan xem duoc hoa don ca toa nha.
 */
@Service
public class CuDanService {

    private final ResidentReadRepository residents;

    CuDanService(ResidentReadRepository residents) { this.residents = residents; }

    @Transactional(readOnly = true)
    public String canHoCuaToi(String userIdHeader) {
        UUID userId;
        try {
            userId = UUID.fromString(userIdHeader);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong xac dinh duoc tai khoan");
        }
        return residents.findById(userId)
                .map(ResidentRead::getApartmentCode)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN,
                        "tai khoan chua duoc gan ho so cu dan"));
    }
}
