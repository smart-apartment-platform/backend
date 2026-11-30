package vn.edu.srp.residence.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelRecipientResponse;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Parcel;
import vn.edu.srp.residence.repository.ParcelRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Don hang ship bao ve nhan ho (spec 2026-10-04-don-hang-ship-design.md).
 *
 * <p>Gateway chi chan theo duong dan; ai duoc lam gi voi don NAO kiem o day theo
 * {@code X-Roles} va {@code X-User-Id} — cung cach VisitorService.
 */
@Service
public class ParcelService {

    private static final Set<String> STAFF_ROLES = Set.of("ADMIN", "MANAGER", "SECURITY");
    private static final List<String> ALL_STATUSES =
            List.of(Parcel.WAITING, Parcel.REQUESTED, Parcel.PICKED_UP, Parcel.CANCELLED);
    private static final int MAX_RECIPIENTS = 20;

    private final ParcelRepository parcels;
    private final ResidentRepository residents;
    private final ResidentNotificationRepository notifications;

    ParcelService(ParcelRepository parcels, ResidentRepository residents,
                  ResidentNotificationRepository notifications) {
        this.parcels = parcels;
        this.residents = residents;
        this.notifications = notifications;
    }

    public List<ParcelRecipientResponse> recipients(String query, String role) {
        requireRole(role, "SECURITY");
        String pattern = likePattern(query);
        if (pattern == null) return List.of();
        return residents.searchParcelRecipients(pattern, PageRequest.of(0, MAX_RECIPIENTS)).stream()
                .map(r -> new ParcelRecipientResponse(r.getId(), r.getFullName(), r.getPhone(),
                        r.getApartmentCode(), r.getBlock()))
                .toList();
    }

    @Transactional
    public ParcelResponse create(CreateParcelRequest req, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        Resident recipient = residents.findById(req.residentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        // Khong tai khoan thi khong ai nhan thong bao va khong ai bam "xac nhan lay" duoc.
        if (!"ACTIVE".equals(recipient.getStatus()) || recipient.getUserId() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "cu dan khong con o hoac chua co tai khoan");
        }
        Parcel p = parcels.save(new Parcel(recipient, req.quantity(), blankToNull(req.note()), userId));
        notifyRecipient(p, "Có hàng tại chốt bảo vệ",
                "Bạn có " + p.getQuantity() + " kiện hàng tại chốt bảo vệ. Mở mục Đơn hàng để xác nhận lấy hàng.",
                "PARCEL_ARRIVED");
        return toResponse(p);
    }

    /**
     * @param status null/rong = moi trang thai. RESIDENT khong bao gio thay CANCELLED (don nhap
     *               nham, khong phai cua ho) va chi thay don co recipient_user_id = minh.
     */
    public PageResponse<ParcelResponse> list(String role, UUID userId, List<String> status, String query,
                                             Integer page, Integer size) {
        List<String> roles = parseRoles(role);
        List<String> statuses = status == null || status.isEmpty() ? ALL_STATUSES : status;
        if (!ALL_STATUSES.containsAll(statuses)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le");
        }
        // Thu tu nam trong JPQL (REQUESTED len dau) — xem ParcelRepository.findForRecipient.
        Pageable pageable = Paging.read(page, size, Sort.unsorted());

        if (roles.stream().anyMatch(STAFF_ROLES::contains)) {
            return PageResponse.from(parcels.findForStaff(statuses, likePattern(query), pageable),
                    ParcelService::toResponse);
        }
        if (roles.contains("RESIDENT")) {
            requireUser(userId);
            List<String> visible = statuses.stream().filter(s -> !Parcel.CANCELLED.equals(s)).toList();
            // IN () rong la loi cu phap SQL, nen tra trang rong ngay.
            Page<Parcel> result = visible.isEmpty()
                    ? Page.empty(pageable)
                    : parcels.findForRecipient(userId, visible, pageable);
            return PageResponse.from(result, ParcelService::toResponse);
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem don hang");
    }

    @Transactional
    public ParcelResponse requestPickup(UUID id, String role, UUID userId) {
        requireRole(role, "RESIDENT");
        requireUser(userId);
        if (parcels.requestPickupIfWaiting(id, userId, Instant.now()) == 0) {
            // Don cua nguoi khac tra 404, khong 403: khong xac nhan cho nguoi doan ID rang don ton tai.
            parcels.findById(id).filter(p -> userId.equals(p.getRecipientUserId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang"));
            throw new ApiException(HttpStatus.CONFLICT, "don hang khong con o trang thai cho nhan");
        }
        return toResponse(load(id));
    }

    @Transactional
    public ParcelResponse handOver(UUID id, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        if (parcels.handOverIfOpen(id, userId, Instant.now()) == 0) {
            throw notFoundOrConflict(id, "don hang da duoc giao hoac da huy");
        }
        Parcel p = load(id);
        notifyRecipient(p, "Đã nhận hàng",
                "Bạn đã nhận " + p.getQuantity() + " kiện hàng tại chốt bảo vệ.", "PARCEL_PICKED_UP");
        return toResponse(p);
    }

    @Transactional
    public ParcelResponse cancel(UUID id, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        if (parcels.cancelIfWaiting(id, userId, Instant.now()) == 0) {
            throw notFoundOrConflict(id, "chi huy duoc don dang cho nhan");
        }
        return toResponse(load(id));
    }

    private Parcel load(UUID id) {
        return parcels.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang"));
    }

    private ApiException notFoundOrConflict(UUID id, String conflictMessage) {
        return parcels.existsById(id)
                ? new ApiException(HttpStatus.CONFLICT, conflictMessage)
                : new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang");
    }

    /**
     * apartment_code PHAI null: findVisible khop PERSONAL theo apartment_code, dat ma can se
     * hien thong bao cho ca can, trai voi "don thuoc ve dung cu dan duoc chon" (spec muc 2).
     */
    private void notifyRecipient(Parcel p, String title, String content, String type) {
        notifications.save(new ResidentNotification("PERSONAL", p.getRecipientUserId(), null, title, content, type));
    }

    private static void requireRole(String role, String required) {
        if (!parseRoles(role).contains(required)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc thao tac don hang");
        }
    }

    private static void requireUser(UUID userId) {
        if (userId == null) throw new ApiException(HttpStatus.BAD_REQUEST, "thieu X-User-Id");
    }

    /** null khi rong — ben goi hieu la "khong loc". */
    private static String likePattern(String query) {
        if (query == null || query.isBlank()) return null;
        return "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static ParcelResponse toResponse(Parcel p) {
        return new ParcelResponse(p.getId(), p.getResidentId(), p.getRecipientUserId(), p.getResidentName(),
                p.getApartmentCode(), p.getQuantity(), p.getNote(), p.getStatus(), p.getReceivedAt(),
                p.getRequestedAt(), p.getClosedAt());
    }
}
