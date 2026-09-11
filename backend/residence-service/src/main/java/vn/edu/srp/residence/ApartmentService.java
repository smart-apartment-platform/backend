package vn.edu.srp.residence;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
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
    public PageResponse<ApartmentResponse> list(Integer page, Integer size) {
        // DUNG hai truy van, khong phai N+1: mot lan lay trang can ho, mot lan lay cu dan
        // dang cu tru roi gop trong bo nho. Hoi cu dan cho TUNG can ho se thanh 1 + N truy van.
        var trang = apartments.findAllBy(Paging.read(page, size, Sort.by("code")));
        Map<String, List<String>> nguoiOTheoCan = residents.findAllByStatus("ACTIVE").stream()
                .collect(Collectors.groupingBy(Resident::getApartmentCode,
                        Collectors.mapping(Resident::getFullName, Collectors.toList())));

        return PageResponse.from(trang, a -> toResponse(a, nguoiOTheoCan.getOrDefault(a.getCode(), List.of())));
    }

    @Transactional
    public ApartmentResponse create(CreateApartmentRequest req) {
        kiemTraTrangThai(req.status());
        if (apartments.existsByCode(req.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "ma can ho nay da ton tai");
        }
        boolean baoTri = "MAINTENANCE".equals(req.status());
        // Khong mac dinh "chua ai o": can bi xoa roi tao lai cung ma van co the da co
        // cu dan ACTIVE tro toi tu truoc (chuyen trang thai cu dan xay ra khi ma can
        // khong con trong danh muc). Mac dinh sai se phat VACANT len billing.apartment_read
        // va lam mat hoa don cua can do.
        List<String> nguoiO = nguoiDangO(req.code());
        String trangThai = tinhTrangThai(baoTri, !nguoiO.isEmpty());
        Apartment a = apartments.save(new Apartment(
                req.code(), req.block(), req.floor(), req.areaSqm(), req.bedrooms(),
                req.bathrooms(), trangThai, req.monthlyFee(), rongThanhNull(req.note())));

        outbox.record(ApartmentEvent.daTao(a, trangThai));
        return toResponse(a, nguoiO);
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

        // Tu nay `status` khong con la "dat trang thai" ma la Y DINH bat/tat bao tri:
        // gui MAINTENANCE la bat, gui OCCUPIED hay VACANT la tat. Gia tri that van do
        // tinhTrangThai quyet dinh.
        boolean baoTri = req.status() != null ? "MAINTENANCE".equals(req.status()) : dangBaoTri(a);
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
        }
        List<String> nguoiO = nguoiDangO(a.getCode());
        String trangThai = tinhTrangThai(baoTri, !nguoiO.isEmpty());
        a.setStatus(trangThai);

        outbox.record(ApartmentEvent.daCapNhat(a, trangThai));
        return toResponse(a, nguoiO);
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

        outbox.record(ApartmentEvent.daXoa(a, a.getStatus()));
        apartments.delete(a);
    }

    /**
     * Tinh lai trang thai cua mot can ho roi ghi cot va phat su kien.
     *
     * <p>Khong phai noi duy nhat ghi {@code apartment.status} — create() va update() cung
     * ghi. Bat bien thuc su can giu la MOI lan ghi cot nay, o bat ky noi nao, deu phai la
     * gia tri tra ve tu {@link #tinhTrangThai}, khong duoc gan tay mot chuoi khac.
     *
     * <p>Goi tu ResidentService moi khi so cu dan doi. Chay trong transaction cua thao tac
     * goi no, nen ban ghi outbox va thay doi du lieu cung song cung chet (Outbox Pattern).
     */
    @Transactional
    public void dongBoTrangThai(String maCanHo) {
        // Khoa hang TRUOC khi dem: neu dem truoc, hai giao dich cung can ho co the xen ke
        // duoi READ COMMITTED, moi ben doc mot snapshot so cu dan cu va cung ket luan
        // "khong doi" — mot ben ghi sai, ben kia bo qua, can ho lech trang thai that su.
        Apartment a = apartments.findByCodeDeGhi(maCanHo).orElse(null);
        if (a == null) {
            return;   // ma can ho khong con trong danh muc — khong co gi de dong bo
        }
        String moi = tinhTrangThai(dangBaoTri(a),
                residents.countByApartmentCodeAndStatus(maCanHo, "ACTIVE") > 0);
        if (moi.equals(a.getStatus())) {
            return;   // khong doi thi khong lam ban topic
        }
        a.setStatus(moi);
        outbox.record(ApartmentEvent.daCapNhat(a, moi));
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
     * Luat trang thai, mot cho duy nhat.
     *
     * <p>Hai nguoi goi cap "co nguoi o" tu hai nguon khac nhau — {@code list()} da co san
     * danh sach nen dung {@code !nguoiO.isEmpty()}, {@code dongBoTrangThai} thi dem bang
     * mot cau COUNT. Neu tach thanh hai ham thi som muon cung lech nhau.
     */
    private static String tinhTrangThai(boolean baoTri, boolean coNguoiO) {
        if (baoTri) {
            return "MAINTENANCE";
        }
        return coNguoiO ? "OCCUPIED" : "VACANT";
    }

    private static boolean dangBaoTri(Apartment a) {
        return "MAINTENANCE".equals(a.getStatus());
    }

    private static ApartmentResponse toResponse(Apartment a, List<String> nguoiO) {
        return new ApartmentResponse(a.getId(), a.getCode(), a.getBlock(), a.getFloor(),
                a.getAreaSqm(), a.getBedrooms(), a.getBathrooms(),
                tinhTrangThai(dangBaoTri(a), !nguoiO.isEmpty()),
                a.getMonthlyFee(), a.getNote(), nguoiO);
    }
}
