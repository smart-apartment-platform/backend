package vn.edu.srp.residence;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PhanTrang;
import vn.edu.srp.common.web.Trang;
import vn.edu.srp.residence.dto.ApartmentResponse;
import vn.edu.srp.residence.dto.CreateApartmentRequest;
import vn.edu.srp.residence.dto.UpdateApartmentRequest;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Nghiep vu can ho.
 *
 * <p>Danh sach nguoi o KHONG luu trong bang apartment ma suy ra tu resident (khop
 * apartment_code). Luu lap thi se co ngay bang can ho hien ten mot nguoi da chuyen di
 * hoac da bi xoa khoi danh ba — dung mot nguon chan ly thi khong bao gio lech.
 */
@Service
public class ApartmentService {

    private static final Set<String> TRANG_THAI_HOP_LE = Set.of("OCCUPIED", "VACANT", "MAINTENANCE");

    private final ApartmentRepository apartments;
    private final ResidentRepository residents;
    private final OutboxRecorder outbox;

    ApartmentService(ApartmentRepository apartments, ResidentRepository residents, OutboxRecorder outbox) {
        this.apartments = apartments;
        this.residents = residents;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Trang<ApartmentResponse> list(Integer page, Integer size) {
        // DUNG hai truy van, khong phai N+1: mot lan lay trang can ho, mot lan lay cu dan
        // dang cu tru roi gop trong bo nho. Hoi cu dan cho TUNG can ho se thanh 1 + N truy van.
        var trang = apartments.findAllBy(PhanTrang.doc(page, size, Sort.by("code")));
        Map<String, List<String>> nguoiOTheoCan = residents.findAllByStatus("ACTIVE").stream()
                .collect(Collectors.groupingBy(Resident::getApartmentCode,
                        Collectors.mapping(Resident::getFullName, Collectors.toList())));

        return Trang.tu(trang, a -> toResponse(a, nguoiOTheoCan.getOrDefault(a.getCode(), List.of())));
    }

    @Transactional
    public ApartmentResponse create(CreateApartmentRequest req) {
        kiemTraTrangThai(req.status());
        if (apartments.existsByCode(req.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "ma can ho nay da ton tai");
        }
        Apartment a = apartments.save(new Apartment(
                req.code(), req.block(), req.floor(), req.areaSqm(), req.bedrooms(),
                req.bathrooms(), req.status(), req.monthlyFee(), rongThanhNull(req.note())));

        outbox.record(ApartmentEvent.daTao(a));
        return toResponse(a, nguoiDangO(a.getCode()));
    }

    @Transactional
    public ApartmentResponse update(UUID id, UpdateApartmentRequest req) {
        Apartment a = apartments.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay can ho"));

        if (req.block() != null) a.setBlock(req.block());
        if (req.floor() != null) a.setFloor(req.floor());
        if (req.areaSqm() != null) a.setAreaSqm(req.areaSqm());
        if (req.bedrooms() != null) a.setBedrooms(req.bedrooms());
        if (req.bathrooms() != null) a.setBathrooms(req.bathrooms());
        if (req.monthlyFee() != null) a.setMonthlyFee(req.monthlyFee());
        if (req.note() != null) a.setNote(rongThanhNull(req.note()));
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
            a.setStatus(req.status());
        }

        outbox.record(ApartmentEvent.daCapNhat(a));
        return toResponse(a, nguoiDangO(a.getCode()));
    }

    @Transactional
    public void delete(UUID id) {
        Apartment a = apartments.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay can ho"));

        // Xoa can ho dang co nguoi o se de lai cu dan tro toi mot ma khong con ton tai —
        // hoa don va kiem soat ra vao deu tra cuu theo ma nay. Bat chuyen cu dan di truoc.
        List<String> dangO = nguoiDangO(a.getCode());
        if (!dangO.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "can ho dang co " + dangO.size() + " cu dan cu tru — chuyen ho di truoc khi xoa");
        }

        outbox.record(ApartmentEvent.daXoa(a));
        apartments.delete(a);
    }

    private List<String> nguoiDangO(String code) {
        return residents.findAllByStatus("ACTIVE").stream()
                .filter(r -> code.equals(r.getApartmentCode()))
                .map(Resident::getFullName)
                .toList();
    }

    private static void kiemTraTrangThai(String v) {
        if (!TRANG_THAI_HOP_LE.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    private static String rongThanhNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }

    /**
     * Trang thai TRA VE luon dung voi thuc te.
     *
     * <p>Truoc day {@code status} la truong nhap tay trong khi danh sach nguoi o la suy ra,
     * ma khong gi buoc chung dong bo — dat can VACANT roi them cu dan vao la co ngay du lieu
     * tu mau thuan. Nay chi MAINTENANCE la quyet dinh cua con nguoi (may moc khong suy ra
     * duoc "dang sua chua"); con co nguoi o hay khong thi dem la biet.
     */
    private static String trangThaiThuc(Apartment a, List<String> nguoiO) {
        if ("MAINTENANCE".equals(a.getStatus())) {
            return "MAINTENANCE";
        }
        return nguoiO.isEmpty() ? "VACANT" : "OCCUPIED";
    }

    private static ApartmentResponse toResponse(Apartment a, List<String> nguoiO) {
        return new ApartmentResponse(a.getId(), a.getCode(), a.getBlock(), a.getFloor(),
                a.getAreaSqm(), a.getBedrooms(), a.getBathrooms(), trangThaiThuc(a, nguoiO),
                a.getMonthlyFee(), a.getNote(), nguoiO);
    }
}
