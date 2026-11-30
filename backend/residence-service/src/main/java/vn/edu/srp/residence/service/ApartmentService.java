package vn.edu.srp.residence.service;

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
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.event.ApartmentEvent;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Nghiep vu can ho.
 *
 * <p>Danh sach nguoi o KHONG luu trong bang apartment ma suy ra tu resident (khop
 * apartment_code). Luu lap thi se co ngay bang can ho hien ten mot nguoi da chuyen di
 * hoac da bi xoa khoi danh ba — dung mot nguon chan ly thi khong bao gio lech.
 */
@Service
public class ApartmentService {

    private static final Set<String> VALID_STATUSES = Set.of("OCCUPIED", "VACANT", "MAINTENANCE");

    private final ApartmentRepository apartments;
    private final ResidentRepository residents;
    private final OutboxRecorder outbox;

    ApartmentService(ApartmentRepository apartments, ResidentRepository residents, OutboxRecorder outbox) {
        this.apartments = apartments;
        this.residents = residents;
        this.outbox = outbox;
    }

    /** Vai tro xem duoc toan bo danh muc can ho (kem ten nguoi o va phi thang). */
    private static final Set<String> DIRECTORY_VIEWER_ROLES = Set.of("ADMIN", "MANAGER");

    /**
     * ADMIN/MANAGER thay toan bo danh muc. Cu dan chi nhan ve can cua chinh minh (trang tong
     * quan cu dan can dien tich, phi thang cua can minh) — khong thay ten nguoi o va phi cua
     * can khac. Vai tro khac bi chan 403 (gateway cung khong cho bao ve vao GET /residence/**).
     *
     * @param roles  header {@code X-Roles} do gateway ghi (gateway xoa ban client tu gui)
     * @param userId header {@code X-User-Id}
     */
    @Transactional(readOnly = true)
    public PageResponse<ApartmentResponse> list(String roles, UUID userId, Integer page, Integer size) {
        List<String> vaiTro = parseRoles(roles);
        if (vaiTro.stream().anyMatch(DIRECTORY_VIEWER_ROLES::contains)) {
            return listAll(page, size);
        }
        if (vaiTro.contains("RESIDENT")) {
            return canCuaMinh(userId);
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh muc can ho");
    }

    private PageResponse<ApartmentResponse> canCuaMinh(UUID userId) {
        List<ApartmentResponse> items = userId == null ? List.of() : residents.findByUserId(userId)
                .filter(r -> "ACTIVE".equals(r.getStatus()))
                .flatMap(r -> apartments.findByCode(r.getApartmentCode()))
                .map(a -> toResponse(a, residents.findAllByApartmentCodeAndStatus(a.getCode(), "ACTIVE").stream()
                        .map(Resident::getFullName).toList()))
                .map(List::of)
                .orElse(List.of());
        return new PageResponse<>(items, 0, Math.max(items.size(), 1), items.size(), items.isEmpty() ? 0 : 1);
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    private PageResponse<ApartmentResponse> listAll(Integer page, Integer size) {
        // DUNG hai truy van, khong phai N+1: mot lan lay trang can ho, mot lan lay cu dan
        // dang cu tru roi gop trong bo nho. Hoi cu dan cho TUNG can ho se thanh 1 + N truy van.
        var apartmentPage = apartments.findAllBy(Paging.read(page, size, Sort.by("code")));
        Map<String, List<String>> occupantsByApartmentCode = residents.findAllByStatus("ACTIVE").stream()
                .collect(Collectors.groupingBy(Resident::getApartmentCode,
                        Collectors.mapping(Resident::getFullName, Collectors.toList())));

        return PageResponse.from(apartmentPage, a -> toResponse(a, occupantsByApartmentCode.getOrDefault(a.getCode(), List.of())));
    }

    @Transactional
    public ApartmentResponse create(CreateApartmentRequest req) {
        validateStatus(req.status());
        if (apartments.existsByCode(req.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "ma can ho nay da ton tai");
        }
        boolean underMaintenance = "MAINTENANCE".equals(req.status());
        // Khong mac dinh "chua ai o": can bi xoa roi tao lai cung ma van co the da co
        // cu dan ACTIVE tro toi tu truoc (chuyen trang thai cu dan xay ra khi ma can
        // khong con trong danh muc). Mac dinh sai se phat VACANT len billing.apartment_read
        // va lam mat hoa don cua can do.
        List<String> occupants = currentOccupants(req.code());
        String status = computeStatus(underMaintenance, !occupants.isEmpty());
        Apartment a = apartments.save(new Apartment(
                req.code(), req.block(), req.floor(), req.areaSqm(), req.bedrooms(),
                req.bathrooms(), status, req.monthlyFee(), blankToNull(req.note())));

        outbox.record(ApartmentEvent.created(a, status));
        return toResponse(a, occupants);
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
        if (req.note() != null) a.setNote(blankToNull(req.note()));

        // Tu nay `status` khong con la "dat trang thai" ma la Y DINH bat/tat bao tri:
        // gui MAINTENANCE la bat, gui OCCUPIED hay VACANT la tat. Gia tri that van do
        // computeStatus quyet dinh.
        boolean underMaintenance = req.status() != null ? "MAINTENANCE".equals(req.status()) : isUnderMaintenance(a);
        if (req.status() != null) {
            validateStatus(req.status());
        }
        List<String> occupants = currentOccupants(a.getCode());
        String status = computeStatus(underMaintenance, !occupants.isEmpty());
        a.setStatus(status);

        outbox.record(ApartmentEvent.updated(a, status));
        return toResponse(a, occupants);
    }

    @Transactional
    public void delete(UUID id) {
        Apartment a = apartments.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay can ho"));

        // Xoa can ho dang co nguoi o se de lai cu dan tro toi mot ma khong con ton tai —
        // hoa don va kiem soat ra vao deu tra cuu theo ma nay. Bat chuyen cu dan di truoc.
        List<String> occupants = currentOccupants(a.getCode());
        if (!occupants.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "can ho dang co " + occupants.size() + " cu dan cu tru — chuyen ho di truoc khi xoa");
        }

        outbox.record(ApartmentEvent.deleted(a, a.getStatus()));
        apartments.delete(a);
    }

    /**
     * Tinh lai trang thai cua mot can ho roi ghi cot va phat su kien.
     *
     * <p>Khong phai noi duy nhat ghi {@code apartment.status} — create() va update() cung
     * ghi. Bat bien thuc su can giu la MOI lan ghi cot nay, o bat ky noi nao, deu phai la
     * gia tri tra ve tu {@link #computeStatus}, khong duoc gan tay mot chuoi khac.
     *
     * <p>Goi tu ResidentService moi khi so cu dan doi. Chay trong transaction cua thao tac
     * goi no, nen ban ghi outbox va thay doi du lieu cung song cung chet (Outbox Pattern).
     */
    @Transactional
    public void syncStatus(String apartmentCode) {
        // Khoa hang TRUOC khi dem: neu dem truoc, hai giao dich cung can ho co the xen ke
        // duoi READ COMMITTED, moi ben doc mot snapshot so cu dan cu va cung ket luan
        // "khong doi" — mot ben ghi sai, ben kia bo qua, can ho lech trang thai that su.
        Apartment a = apartments.findByCodeForUpdate(apartmentCode).orElse(null);
        if (a == null) {
            return;   // ma can ho khong con trong danh muc — khong co gi de dong bo
        }
        String newStatus = computeStatus(isUnderMaintenance(a),
                residents.countByApartmentCodeAndStatus(apartmentCode, "ACTIVE") > 0);
        if (newStatus.equals(a.getStatus())) {
            return;   // khong doi thi khong lam ban topic
        }
        a.setStatus(newStatus);
        outbox.record(ApartmentEvent.updated(a, newStatus));
    }

    private List<String> currentOccupants(String code) {
        return residents.findAllByStatus("ACTIVE").stream()
                .filter(r -> code.equals(r.getApartmentCode()))
                .map(Resident::getFullName)
                .toList();
    }

    private static void validateStatus(String v) {
        if (!VALID_STATUSES.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }

    /**
     * Luat trang thai, mot cho duy nhat.
     *
     * <p>Hai nguoi goi cap "co nguoi o" tu hai nguon khac nhau — {@code list()} da co san
     * danh sach nen dung {@code !nguoiO.isEmpty()}, {@code syncStatus} thi dem bang
     * mot cau COUNT. Neu tach thanh hai ham thi som muon cung lech nhau.
     */
    private static String computeStatus(boolean underMaintenance, boolean hasOccupants) {
        if (underMaintenance) {
            return "MAINTENANCE";
        }
        return hasOccupants ? "OCCUPIED" : "VACANT";
    }

    private static boolean isUnderMaintenance(Apartment a) {
        return "MAINTENANCE".equals(a.getStatus());
    }

    private static ApartmentResponse toResponse(Apartment a, List<String> occupants) {
        return new ApartmentResponse(a.getId(), a.getCode(), a.getBlock(), a.getFloor(),
                a.getAreaSqm(), a.getBedrooms(), a.getBathrooms(),
                computeStatus(isUnderMaintenance(a), !occupants.isEmpty()),
                a.getMonthlyFee(), a.getNote(), occupants);
    }
}
