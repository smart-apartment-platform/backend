package vn.edu.srp.residence.service;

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
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

@Service
public class HouseholdService {

    private static final Set<String> VALID_STATUSES = Set.of("APPROVED", "PENDING", "MOVED_OUT");
    private static final Set<String> DIRECTORY_VIEWER_ROLES = Set.of("ADMIN", "MANAGER");
    private static final Set<String> VALID_RELATIONS = Set.of(
            "SPOUSE", "CHILD", "PARENT", "SIBLING", "GRANDPARENT", "GRANDCHILD", "RELATIVE", "TENANT", "OTHER");

    private final HouseholdRepository householdRepository;
    private final ApartmentRepository apartmentRepository;
    private final ResidentRepository residentRepository;
    private final HouseholdPortalService householdPortal;

    HouseholdService(HouseholdRepository householdRepository, ApartmentRepository apartmentRepository,
                     ResidentRepository residentRepository, HouseholdPortalService householdPortal) {
        this.householdRepository = householdRepository;
        this.apartmentRepository = apartmentRepository;
        this.residentRepository = residentRepository;
        this.householdPortal = householdPortal;
    }

    private void validateApartmentCode(String apartmentCode, UUID currentId) {
        if (!apartmentRepository.existsByCode(apartmentCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + apartmentCode + " khong co trong danh muc — them can ho truoc");
        }
        if (householdRepository.existsActiveHousehold(apartmentCode, "MOVED_OUT", currentId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + apartmentCode + " dang co ho gia dinh sinh song, vui long chuyen ho cu truoc khi them ho moi");
        }
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdResponse> list(String role, Integer page, Integer size) {
        if (parseRoles(role).stream().noneMatch(DIRECTORY_VIEWER_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba ho gia dinh");
        }
        Page<Household> p = householdRepository.findAllWithMembers(
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(p, HouseholdService::toResponse);
    }

    @Transactional
    public HouseholdResponse create(CreateHouseholdRequest req) {
        validateStatus(req.status());
        validateApartmentCode(req.apartment(), null);
        validateHead(req.members());

        Household h = new Household(req.apartment(), req.moveInDate(), req.status());
        for (HouseholdMemberDto dto : req.members()) {
            HouseholdMember member = new HouseholdMember(dto.name(), dto.isHead(), dto.relation(), dto.dob(), dto.phone(), dto.job());
            member.setResidentId(dto.residentId());
            h.addMember(member);
        }
        h = householdRepository.save(h);
        return toResponse(h);
    }

    @Transactional
    public HouseholdResponse update(UUID id, UpdateHouseholdRequest req) {
        Household h = householdRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh"));

        if (req.apartment() != null) {
            validateApartmentCode(req.apartment(), id);
            h.setApartmentCode(req.apartment());
        }
        if (req.moveInDate() != null) h.setMoveInDate(req.moveInDate());
        boolean vuaChuyenDi = "MOVED_OUT".equals(req.status()) && !"MOVED_OUT".equals(h.getStatus());
        if (req.status() != null) {
            validateStatus(req.status());
            h.setStatus(req.status());
        }

        if (req.members() != null) {
            validateHead(req.members());
            loaiHoSoBiBo(h, req.members());
            h.clearMembers();
            // Hibernate chay INSERT truoc DELETE trong cung mot flush: chu ho moi dap vao unique
            // "mot chu ho/ho" (V18) khi chu ho cu chua bi xoa -> 409. Xoa het truoc roi moi them.
            householdRepository.flush();
            for (HouseholdMemberDto dto : req.members()) {
                HouseholdMember member = new HouseholdMember(dto.name(), dto.isHead(), dto.relation(), dto.dob(), dto.phone(), dto.job());
                member.setResidentId(dto.residentId());
                h.addMember(member);
            }
        }

        if (vuaChuyenDi) {
            // Ca ho chuyen di: thu hoi nhu khi bo tung nguoi.
            thuHoi(h, h.getMembers().stream().map(HouseholdMember::getResidentId));
        }

        h = householdRepository.save(h);
        return toResponse(h);
    }

    /**
     * Thanh vien bi bo khoi danh sach: ho so KHONG tai khoan thi xoa khuon mat + MOVED_OUT
     * (khong con ai quan ly ho so do). Co tai khoan thi chi bo lien ket nhu cu.
     */
    private void loaiHoSoBiBo(Household h, List<HouseholdMemberDto> moi) {
        Set<UUID> conLai = moi.stream().map(HouseholdMemberDto::residentId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        thuHoi(h, h.getMembers().stream().map(HouseholdMember::getResidentId)
                .filter(rid -> rid != null && !conLai.contains(rid)));
    }

    /**
     * Ho so khong tai khoan roi khoi household h: xoa khuon mat + MOVED_OUT. Bo qua nguoi
     * van la thanh vien mot household APPROVED khac (chi doi ho, khong chuyen di).
     */
    private void thuHoi(Household h, java.util.stream.Stream<UUID> residentIds) {
        residentIds.filter(java.util.Objects::nonNull).distinct()
                .filter(rid -> !householdRepository.conOHoKhac(rid, h.getId()))
                .forEach(rid -> residentRepository.findById(rid)
                        .filter(r -> r.getUserId() == null)
                        .ifPresent(householdPortal::loaiKhoiSoHo));
    }

    @Transactional
    public void delete(UUID id) {
        Household h = householdRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh"));
        thuHoi(h, h.getMembers().stream().map(HouseholdMember::getResidentId));
        householdRepository.delete(h);
    }

    private static void validateStatus(String v) {
        if (!VALID_STATUSES.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    /**
     * Kiem tra ca danh sach thanh vien va tra ve chinh chu ho.
     *
     * <p>Truoc day chu ho duoc tim bang cach so khop dung chuoi "Chủ hộ" co dau. Nay la mot
     * co, nen go thieu dau hay doi nhan hien thi o frontend deu khong pha duoc gi.
     */
    private static HouseholdMemberDto validateHead(List<HouseholdMemberDto> members) {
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
            if (m.relation() != null && !VALID_RELATIONS.contains(m.relation())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "quan he khong hop le: " + m.relation());
            }
        }
        List<HouseholdMemberDto> heads = members.stream().filter(HouseholdMemberDto::isHead).toList();
        if (heads.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phai co dung 1 chu ho");
        }
        if (heads.size() > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi duoc phep co 1 chu ho");
        }
        return heads.get(0);
    }

    private static HouseholdResponse toResponse(Household h) {
        List<HouseholdMemberDto> memberDtos = h.getMembers().stream()
                .map(m -> new HouseholdMemberDto(m.getId().toString(), m.getFullName(), m.isHead(),
                        m.getRelation(), m.getDob(), m.getPhone(), m.getJob(), m.getResidentId()))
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
