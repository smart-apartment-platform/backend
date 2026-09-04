package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.PhanTrang;
import vn.edu.srp.common.web.Trang;
import vn.edu.srp.residence.dto.CreateHouseholdRequest;
import vn.edu.srp.residence.dto.HouseholdMemberDto;
import vn.edu.srp.residence.dto.HouseholdResponse;
import vn.edu.srp.residence.dto.UpdateHouseholdRequest;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class HouseholdService {

    private static final Set<String> TRANG_THAI_HOP_LE = Set.of("APPROVED", "PENDING", "MOVED_OUT");
    private static final Set<String> DUOC_XEM_DANH_BA = Set.of("ADMIN", "MANAGER");

    private final HouseholdRepository householdRepository;
    private final ApartmentRepository apartmentRepository;

    HouseholdService(HouseholdRepository householdRepository, ApartmentRepository apartmentRepository) {
        this.householdRepository = householdRepository;
        this.apartmentRepository = apartmentRepository;
    }

    private void kiemTraMaCanHo(String maCanHo, UUID currentId) {
        if (!apartmentRepository.existsByCode(maCanHo)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + maCanHo + " khong co trong danh muc — them can ho truoc");
        }
        if (householdRepository.existsActiveHousehold(maCanHo, "MOVED_OUT", currentId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + maCanHo + " dang co ho gia dinh sinh song, vui long chuyen ho cu truoc khi them ho moi");
        }
    }

    private String timTenChuHo(List<HouseholdMemberDto> members) {
        if (members == null || members.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ho gia dinh phai co it nhat mot thanh vien");
        }
        List<HouseholdMemberDto> chuHoList = members.stream()
                .filter(m -> "Chủ hộ".equals(m.relation()))
                .toList();
        if (chuHoList.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phai co dung 1 thanh vien la Chu ho");
        }
        if (chuHoList.size() > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi duoc phep co 1 Chu ho");
        }
        return chuHoList.get(0).name();
    }

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public Trang<HouseholdResponse> list(String vaiTro, Integer page, Integer size) {
        if (docVaiTro(vaiTro).stream().noneMatch(DUOC_XEM_DANH_BA::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba ho gia dinh");
        }
        Page<Household> p = householdRepository.findAllWithMembers(
                PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return Trang.tu(p, HouseholdService::toResponse);
    }

    @Transactional
    public HouseholdResponse create(CreateHouseholdRequest req) {
        kiemTraTrangThai(req.status());
        kiemTraMaCanHo(req.apartment(), null);

        String headName = timTenChuHo(req.members());

        Household h = new Household(req.apartment(), headName, req.moveInDate(), req.status());
        if (req.members() != null) {
            for (HouseholdMemberDto dto : req.members()) {
                h.addMember(new HouseholdMember(dto.name(), dto.relation(), dto.dob(), dto.phone(), dto.job()));
            }
        }
        h = householdRepository.save(h);
        return toResponse(h);
    }

    @Transactional
    public HouseholdResponse update(UUID id, UpdateHouseholdRequest req) {
        Household h = householdRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh"));

        if (req.apartment() != null) {
            kiemTraMaCanHo(req.apartment(), id);
            h.setApartmentCode(req.apartment());
        }
        if (req.moveInDate() != null) h.setMoveInDate(req.moveInDate());
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
            h.setStatus(req.status());
        }

        if (req.members() != null) {
            String headName = timTenChuHo(req.members());
            h.setHeadName(headName);
            h.clearMembers();
            for (HouseholdMemberDto dto : req.members()) {
                h.addMember(new HouseholdMember(dto.name(), dto.relation(), dto.dob(), dto.phone(), dto.job()));
            }
        }

        h = householdRepository.save(h);
        return toResponse(h);
    }

    @Transactional
    public void delete(UUID id) {
        Household h = householdRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh"));
        householdRepository.delete(h);
    }

    private static void kiemTraTrangThai(String v) {
        if (!TRANG_THAI_HOP_LE.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    private static HouseholdResponse toResponse(Household h) {
        List<HouseholdMemberDto> memberDtos = h.getMembers().stream()
                .map(m -> new HouseholdMemberDto(m.getId().toString(), m.getFullName(), m.getRelation(), m.getDob(), m.getPhone(), m.getJob()))
                .collect(Collectors.toList());
        return new HouseholdResponse(
                h.getId(), h.getApartmentCode(), h.getHeadName(), h.getMoveInDate(), h.getStatus(), memberDtos
        );
    }
}
