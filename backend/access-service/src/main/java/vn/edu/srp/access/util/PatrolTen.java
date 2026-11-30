package vn.edu.srp.access.util;

import org.springframework.http.HttpStatus;
import vn.edu.srp.access.exception.AccessApiException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.dto.PatrolDto;
import vn.edu.srp.access.entity.PhanCong;

/** Tien ich dung chung trong goi tuan tra: ten theo id va kiem khoang ngay. */
public final class PatrolTen {
    private PatrolTen() { }

    /** Mot lan xem lich/bao cao toi da ~2 thang. */
    static final long LICH_TOI_DA_NGAY = 62;

    public static Map<UUID, String> tenKhuVuc(KhuVucRepository khuVuc) {
        return khuVuc.findAll().stream().collect(Collectors.toMap(KhuVuc::getId, KhuVuc::getTen));
    }

    public static Map<UUID, String> tenCa(CaTrucRepository ca) {
        return ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, CaTruc::getTen));
    }

    public static PatrolDto.PhanCongResponse tra(PhanCong p, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        return new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(), p.getCaTrucId(), tenCa.get(p.getCaTrucId()),
                p.getKhuVucId(), tenKhuVuc.get(p.getKhuVucId()), p.getBaoVeId(), p.getBaoVeTen());
    }

    public static void kiemKhoangNgay(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "ngay ket thuc truoc ngay bat dau");
        }
        if (ChronoUnit.DAYS.between(from, to) >= LICH_TOI_DA_NGAY) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "chi xem toi da " + LICH_TOI_DA_NGAY + " ngay mot lan");
        }
    }
}
