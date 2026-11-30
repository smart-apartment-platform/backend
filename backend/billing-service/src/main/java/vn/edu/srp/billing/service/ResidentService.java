package vn.edu.srp.billing.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.ResidentEventListener;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

/**
 * Chot duy nhat tra loi "can ho cua toi".
 *
 * <p>MOI duong /toi phai di qua day. Khong duoc noi quyen tren endpoint san co roi loc tay:
 * chi can mot lan quen goi ham loc la cu dan xem duoc hoa don ca toa nha.
 */
@Service
public class ResidentService {

    private final ResidentReadRepository residents;

    public ResidentService(ResidentReadRepository residents) { this.residents = residents; }

    @Transactional(readOnly = true)
    public String myApartment(String userIdHeader) {
        UUID userId;
        try {
            userId = UUID.fromString(userIdHeader);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong xac dinh duoc tai khoan");
        }
        ResidentRead r = residents.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN,
                        "tai khoan chua duoc gan ho so cu dan"));
        // Ban ghi VAN CON sau khi cu dan chuyen di — resident.deactivated chi doi status thanh
        // MOVED_OUT (ResidentEventListener), khong xoa. Doc no ma khong xet trang thai la de nguoi
        // o cu doc hoa don cua can ho do MAI MAI, ke ca nhung hoa don phat cho nguoi dang o. Do la
        // vi pham tieu chi "khong thay can khac" theo mot duong khac.
        //
        // Thong diep KHAC han nhanh "chua co ho so": hai tinh huong nay can hai cach xu ly khac
        // nhau o giao dien (mot cai la thieu thiet lap, cai kia la khong con quyen), va nhap chung
        // mot cau thi nguoi truc khong phan biet duoc trong log.
        if (!"ACTIVE".equals(r.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "ho so cu dan khong con hieu luc cho can ho nay");
        }
        return r.getApartmentCode();
    }
}
