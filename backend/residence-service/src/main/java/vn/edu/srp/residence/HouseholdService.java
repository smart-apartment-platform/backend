package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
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
    private static final Set<String> QUAN_HE_HOP_LE = Set.of(
            "SPOUSE", "CHILD", "PARENT", "SIBLING", "GRANDPARENT", "GRANDCHILD", "RELATIVE", "TENANT", "OTHER");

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

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdResponse> list(String vaiTro, Integer page, Integer size) {
        if (docVaiTro(vaiTro).stream().noneMatch(DUOC_XEM_DANH_BA::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba ho gia dinh");
        }
        Page<Household> p = householdRepository.findAllWithMembers(
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(p, HouseholdService::toResponse);
    }

    @Transactional
    public HouseholdResponse create(CreateHouseholdRequest req) {
        kiemTraTrangThai(req.status());
        kiemTraMaCanHo(req.apartment(), null);
        kiemTraChuHo(req.members());

        Household h = new Household(req.apartment(), req.moveInDate(), req.status());
        for (HouseholdMemberDto dto : req.members()) {
            h.addMember(new HouseholdMember(dto.name(), dto.isHead(), dto.relation(), dto.dob(), dto.phone(), dto.job()));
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
            kiemTraChuHo(req.members());
            h.clearMembers();
            for (HouseholdMemberDto dto : req.members()) {
                h.addMember(new HouseholdMember(dto.name(), dto.isHead(), dto.relation(), dto.dob(), dto.phone(), dto.job()));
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

    /**
     * Kiem tra ca danh sach thanh vien va tra ve chinh chu ho.
     *
     * <p>Truoc day chu ho duoc tim bang cach so khop dung chuoi "Chủ hộ" co dau. Nay la mot
     * co, nen go thieu dau hay doi nhan hien thi o frontend deu khong pha duoc gi.
     */
    private static HouseholdMemberDto kiemTraChuHo(List<HouseholdMemberDto> members) {
        if (members == null || members.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ho gia dinh phai co it nhat mot thanh vien");
        }
        for (HouseholdMemberDto m : members) {
            if (m.isHead() && m.relation() != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "chu ho khong co quan he voi chinh minh");
            }
            if (!m.isHead() && m.relation() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "thieu quan he cua thanh vien " + m.name());
            }
            if (m.relation() != null && !QUAN_HE_HOP_LE.contains(m.relation())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "quan he khong hop le: " + m.relation());
            }
        }
        List<HouseholdMemberDto> chuHo = members.stream().filter(HouseholdMemberDto::isHead).toList();
        if (chuHo.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phai co dung 1 chu ho");
        }
        if (chuHo.size() > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi duoc phep co 1 chu ho");
        }
        return chuHo.get(0);
    }

    private static HouseholdResponse toResponse(Household h) {
        List<HouseholdMemberDto> memberDtos = h.getMembers().stream()
                .map(m -> new HouseholdMemberDto(m.getId().toString(), m.getFullName(), m.isHead(),
                        m.getRelation(), m.getDob(), m.getPhone(), m.getJob()))
                .collect(Collectors.toList());
        // Suy ra thay vi doc cot: doi ten chu ho o bang thanh vien la response doi theo ngay.
        String headName = h.getMembers().stream()
                .filter(HouseholdMember::isHead)
                .map(HouseholdMember::getFullName)
                .findFirst()
                .orElse("");
        return new HouseholdResponse(
                h.getId(), h.getApartmentCode(), headName, h.getMoveInDate(), h.getStatus(), memberDtos
        );
    }
}
