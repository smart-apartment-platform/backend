package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.residence.dto.RegisterTemporaryResidenceRequest;
import vn.edu.srp.residence.dto.TemporaryResidenceReadinessResponse;
import vn.edu.srp.residence.dto.TemporaryResidenceRegistrationResponse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/** Nghiệp vụ kiểm tra hồ sơ và ghi nhận tạm trú cho ban quản lý. */
@Service
public class TemporaryResidenceService {

    private static final Set<String> DUOC_THUC_HIEN = Set.of("ADMIN", "MANAGER");
    private static final Map<String, String> TRUONG_BAT_BUOC = new LinkedHashMap<>();

    static {
        TRUONG_BAT_BUOC.put("fullName", "Họ và tên");
        TRUONG_BAT_BUOC.put("idCard", "Số CCCD");
        TRUONG_BAT_BUOC.put("gender", "Giới tính");
        TRUONG_BAT_BUOC.put("dateOfBirth", "Ngày sinh trên CCCD");
        TRUONG_BAT_BUOC.put("nationality", "Quốc tịch");
        TRUONG_BAT_BUOC.put("hometown", "Quê quán");
        TRUONG_BAT_BUOC.put("address", "Nơi thường trú");
        TRUONG_BAT_BUOC.put("issueDate", "Ngày cấp CCCD");
        TRUONG_BAT_BUOC.put("expiryDate", "Ngày hết hạn CCCD");
        TRUONG_BAT_BUOC.put("phone", "Số điện thoại");
        TRUONG_BAT_BUOC.put("block", "Tòa nhà");
        TRUONG_BAT_BUOC.put("apartmentCode", "Căn hộ");
        TRUONG_BAT_BUOC.put("joinDate", "Ngày bắt đầu cư trú");
    }

    private final ResidentRepository residents;
    private final HouseholdRepository households;
    private final ApartmentRepository apartments;

    TemporaryResidenceService(ResidentRepository residents, HouseholdRepository households,
                              ApartmentRepository apartments) {
        this.residents = residents;
        this.households = households;
        this.apartments = apartments;
    }

    @Transactional(readOnly = true)
    public List<TemporaryResidenceReadinessResponse> readiness(String vaiTro) {
        kiemTraQuyen(vaiTro);
        return residents.findAll().stream()
                .sorted(Comparator.comparing(Resident::getCreatedAt).reversed())
                .map(this::toReadiness)
                .toList();
    }

    @Transactional
    public TemporaryResidenceRegistrationResponse register(String vaiTro, UUID residentId,
                                                            RegisterTemporaryResidenceRequest request) {
        kiemTraQuyen(vaiTro);
        Resident resident = residents.findById(residentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));

        TemporaryResidenceReadinessResponse status = toReadiness(resident);
        if (!status.profileComplete()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "ho so chua du thong tin: " + String.join(", ", status.missingFields()));
        }
        if ("MOVED_OUT".equals(resident.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "cu dan da chuyen di, khong the dang ky tam tru");
        }

        List<Household> registeredElsewhere = new ArrayList<>();
        registeredElsewhere.addAll(households.findByResidentIdAndStatus(residentId, "APPROVED"));
        registeredElsewhere.addAll(households.findByResidentIdAndStatus(residentId, "PENDING"));
        if (!registeredElsewhere.isEmpty()) {
            Household current = registeredElsewhere.get(0);
            if (!current.getApartmentCode().equals(resident.getApartmentCode())) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "cu dan da duoc ghi nhan tam tru tai can ho " + current.getApartmentCode());
            }
            if ("PENDING".equals(current.getStatus())) {
                current.setStatus("APPROVED");
                current = households.save(current);
            }
            return toRegistration(resident, current, "Cư dân đã được ghi nhận trong sổ tạm trú của căn hộ.");
        }

        if (!apartments.existsByCode(resident.getApartmentCode())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can ho cua cu dan khong con trong danh muc");
        }

        Household household = households
                .findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(resident.getApartmentCode(), "APPROVED")
                .orElseGet(() -> households
                        .findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(resident.getApartmentCode(), "PENDING")
                        .orElse(null));

        if (household == null) {
            household = new Household(resident.getApartmentCode(), request.moveInDate(), "APPROVED");
        } else if ("PENDING".equals(household.getStatus())) {
            household.setStatus("APPROVED");
        }

        HouseholdMember member = new HouseholdMember(
                resident.getFullName(), false, "TENANT", resident.getDateOfBirth(), resident.getPhone(), null);
        member.setResidentId(resident.getId());
        household.addMember(member);
        household = households.save(household);
        return toRegistration(resident, household, "Đã ghi nhận cư dân vào sổ tạm trú nội bộ.");
    }

    private TemporaryResidenceReadinessResponse toReadiness(Resident resident) {
        List<String> missing = new ArrayList<>();
        if (isBlank(resident.getFullName())) missing.add(TRUONG_BAT_BUOC.get("fullName"));
        if (isBlank(resident.getIdCard())) missing.add(TRUONG_BAT_BUOC.get("idCard"));
        if (isBlank(resident.getGender())) missing.add(TRUONG_BAT_BUOC.get("gender"));
        if (resident.getDateOfBirth() == null) missing.add(TRUONG_BAT_BUOC.get("dateOfBirth"));
        if (isBlank(resident.getNationality())) missing.add(TRUONG_BAT_BUOC.get("nationality"));
        if (isBlank(resident.getHometown())) missing.add(TRUONG_BAT_BUOC.get("hometown"));
        if (isBlank(resident.getAddress())) missing.add(TRUONG_BAT_BUOC.get("address"));
        if (resident.getIssueDate() == null) missing.add(TRUONG_BAT_BUOC.get("issueDate"));
        if (resident.getExpiryDate() == null) missing.add(TRUONG_BAT_BUOC.get("expiryDate"));
        if (isBlank(resident.getPhone())) missing.add(TRUONG_BAT_BUOC.get("phone"));
        if (isBlank(resident.getBlock())) missing.add(TRUONG_BAT_BUOC.get("block"));
        if (isBlank(resident.getApartmentCode())) missing.add(TRUONG_BAT_BUOC.get("apartmentCode"));
        if (resident.getJoinDate() == null) missing.add(TRUONG_BAT_BUOC.get("joinDate"));
        if (!"VERIFIED".equals(resident.getVerificationStatus())) missing.add("Xác thực CCCD");
        if (!"ACTIVE".equals(resident.getStatus())) missing.add("Trạng thái đang cư trú");

        List<Household> registered = households.findByResidentIdAndStatus(resident.getId(), "APPROVED");
        Household household = registered.isEmpty() ? null : registered.get(0);
        // Co trong so ho APPROVED chua phai da ghi nhan tam tru: chu ho tu them thanh vien qua
        // cong cu dan cung tao dong household_member. register() chi ghi nhan ho so du dieu kien,
        // nen "da dang ky" = co trong so ho VA ho so da xac thuc CCCD, du thong tin cu tru.
        boolean daDangKy = household != null && missing.isEmpty();
        return new TemporaryResidenceReadinessResponse(
                resident.getId(), resident.getUserId(), resident.getFullName(), resident.getBlock(), resident.getApartmentCode(),
                resident.getVerificationStatus(), missing.isEmpty(), daDangKy,
                List.copyOf(missing), household == null ? null : household.getId());
    }

    private static TemporaryResidenceRegistrationResponse toRegistration(Resident resident, Household household,
                                                                          String message) {
        return new TemporaryResidenceRegistrationResponse(resident.getId(), household.getId(),
                household.getApartmentCode(), household.getStatus(), household.getMoveInDate(), message);
    }

    private static void kiemTraQuyen(String header) {
        if (docVaiTro(header).stream().noneMatch(DUOC_THUC_HIEN::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen quan ly dang ky tam tru");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }
}
