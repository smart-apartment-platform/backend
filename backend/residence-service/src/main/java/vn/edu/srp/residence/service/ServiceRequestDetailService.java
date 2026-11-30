package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;
import vn.edu.srp.residence.entity.ServiceRequestAttachment;
import vn.edu.srp.residence.repository.ServiceRequestAttachmentRepository;
import vn.edu.srp.residence.entity.ServiceRequestHistory;
import vn.edu.srp.residence.repository.ServiceRequestHistoryRepository;

/** Phan anh: dinh kem, dong thoi gian, danh gia va ghep vao response (tach khoi ResidentPortalService). */
@Service
public class ServiceRequestDetailService {
    static final Set<String> LOAI = Set.of("DIEN", "NUOC", "THIET_BI", "THANG_MAY", "TIENG_ON", "VE_SINH", "AN_NINH", "KHAC");
    static final int TOI_DA_DINH_KEM = 5;
    private static final Pattern URL_DINH_KEM = Pattern.compile(
            "^/api/v1/residence/files/[A-Za-z0-9-]+\\.(jpg|jpeg|png|webp|mp4|webm|mov)$", Pattern.CASE_INSENSITIVE);
    private static final Set<String> DUOI_VIDEO = Set.of("mp4", "webm", "mov");

    private final ServiceRequestAttachmentRepository attachments;
    private final ServiceRequestHistoryRepository history;
    private final ResidentServiceRequestRepository requests;

    public ServiceRequestDetailService(ServiceRequestAttachmentRepository attachments,
                                ServiceRequestHistoryRepository history,
                                ResidentServiceRequestRepository requests) {
        this.attachments = attachments; this.history = history; this.requests = requests;
    }

    /** Ma loai chuan hoa (in hoa); sai ma thi 400. */
    String kiemTraLoai(String category) {
        String code = category == null ? "" : category.trim().toUpperCase();
        if (!LOAI.contains(code)) throw new ApiException(HttpStatus.BAD_REQUEST, "loai yeu cau khong hop le");
        return code;
    }

    void kiemTraDinhKem(List<ResidentPortalDto.RequestAttachment> list) {
        if (list == null) return;
        if (list.size() > TOI_DA_DINH_KEM) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "toi da " + TOI_DA_DINH_KEM + " tep dinh kem");
        }
        for (ResidentPortalDto.RequestAttachment a : list) {
            Matcher m = a == null || a.url() == null || a.url().length() > 300 ? null : URL_DINH_KEM.matcher(a.url());
            if (m == null || !m.matches()) throw new ApiException(HttpStatus.BAD_REQUEST, "duong dan tep dinh kem khong hop le");
            boolean video = DUOI_VIDEO.contains(m.group(1).toLowerCase());
            if (!(video ? "VIDEO" : "IMAGE").equals(a.kind())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "loai tep dinh kem khong khop duoi tep");
            }
        }
    }

    @Transactional
    void luuDinhKem(UUID requestId, List<ResidentPortalDto.RequestAttachment> list) {
        if (list == null) return;
        List<ServiceRequestAttachment> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            rows.add(new ServiceRequestAttachment(requestId, list.get(i).url(), list.get(i).kind(), i));
        }
        attachments.saveAll(rows);
    }

    void ghiLichSu(UUID requestId, String status, String note, UUID actorUserId, String actorRole) {
        String ghiChu = note == null || note.isBlank() ? null : note.trim();
        history.save(new ServiceRequestHistory(requestId, status, ghiChu, actorUserId, actorRole));
    }

    /** ADMIN neu header co ADMIN, MANAGER neu co MANAGER, con lai (bao ve duoc giao viec) la SECURITY. */
    static String vaiTroQuanLy(String xRoles) {
        boolean manager = false, security = false;
        if (xRoles != null) {
            for (String r : xRoles.split(",")) {
                String v = r.trim().toUpperCase(java.util.Locale.ROOT);
                if (v.equals("ADMIN")) return "ADMIN";
                manager |= v.equals("MANAGER");
                security |= v.equals("SECURITY");
            }
        }
        return !manager && security ? "SECURITY" : "MANAGER";
    }

    @Transactional
    public ResidentPortalDto.ServiceRequest rate(UUID userId, UUID requestId, ResidentPortalDto.RateServiceRequest req) {
        ResidentServiceRequest request = requests.findById(requestId)
                .filter(r -> userId.equals(r.getUserId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay yeu cau dich vu"));
        if (!"DONE".equals(request.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "chi danh gia duoc khi yeu cau da hoan tat");
        }
        if (request.getRating() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau da duoc danh gia");
        }
        String comment = req.comment() == null || req.comment().isBlank() ? null : req.comment().trim();
        if (requests.rateIfUnrated(requestId, req.rating().shortValue(), comment, java.time.Instant.now()) == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau da duoc danh gia");
        }
        ResidentServiceRequest rated = requests.findById(requestId).orElse(request);
        return toDtos(List.of(rated)).get(0);
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.ServiceRequest> toDtos(List<ResidentServiceRequest> list) {
        Maps m = load(list);
        return list.stream().map(r -> new ResidentPortalDto.ServiceRequest(r.getId(), r.getTitle(), r.getCategory(),
                r.getDetail(), r.getCreatedAt(), r.getStatus(), m.files(r.getId()), m.timeline(r.getId()),
                r.getRating(), r.getRatingComment(), r.getRatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminServiceRequest> toAdminDtos(List<ResidentServiceRequest> list) {
        Maps m = load(list);
        java.time.Instant now = java.time.Instant.now();
        return list.stream().map(r -> new ResidentPortalDto.AdminServiceRequest(r.getId(), r.getTitle(), r.getCategory(),
                r.getDetail(), r.getApartmentCode(), r.getCreatedAt(), r.getUpdatedAt(), r.getStatus(),
                m.files(r.getId()), m.timeline(r.getId()), r.getRating(), r.getRatingComment(), r.getRatedAt(),
                r.getAssigneeId(), r.getAssigneeName(), r.getPriority(), r.getDueAt(), quaHan(r, now))).toList();
    }

    /** Qua han: co han, han da qua va yeu cau chua DONE/CANCELLED. */
    static boolean quaHan(ResidentServiceRequest r, java.time.Instant now) {
        return r.getDueAt() != null && r.getDueAt().isBefore(now)
                && !"DONE".equals(r.getStatus()) && !"CANCELLED".equals(r.getStatus());
    }

    private Maps load(List<ResidentServiceRequest> list) {
        Collection<UUID> ids = list.stream().map(ResidentServiceRequest::getId).toList();
        if (ids.isEmpty()) return new Maps(Map.of(), Map.of());
        Map<UUID, List<ResidentPortalDto.RequestAttachment>> files = attachments
                .findAllByRequestIdInOrderBySortOrderAsc(ids).stream()
                .collect(Collectors.groupingBy(ServiceRequestAttachment::getRequestId,
                        Collectors.mapping(a -> new ResidentPortalDto.RequestAttachment(a.getUrl(), a.getKind()), Collectors.toList())));
        Map<UUID, List<ResidentPortalDto.RequestHistoryEntry>> timeline = history
                .findAllByRequestIdInOrderByCreatedAtAsc(ids).stream()
                .collect(Collectors.groupingBy(ServiceRequestHistory::getRequestId,
                        Collectors.mapping(h -> new ResidentPortalDto.RequestHistoryEntry(h.getStatus(), h.getNote(),
                                h.getActorRole(), h.getCreatedAt()), Collectors.toList())));
        return new Maps(files, timeline);
    }

    private record Maps(Map<UUID, List<ResidentPortalDto.RequestAttachment>> files,
                        Map<UUID, List<ResidentPortalDto.RequestHistoryEntry>> timeline) {
        List<ResidentPortalDto.RequestAttachment> files(UUID id) { return files.getOrDefault(id, List.of()); }
        List<ResidentPortalDto.RequestHistoryEntry> timeline(UUID id) { return timeline.getOrDefault(id, List.of()); }
    }
}
