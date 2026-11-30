package vn.edu.srp.residence.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.entity.Emergency;
import vn.edu.srp.residence.event.EmergencyEvent;
import vn.edu.srp.residence.repository.EmergencyRepository;
import vn.edu.srp.residence.entity.EmergencyStatus;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Nghiep vu ca khan cap (spec 2026-10-05 muc 4).
 *
 * <p>Phan quyen theo VAI TRO nam o gateway (chi SECURITY goi duoc tiep nhan/dong ca). O day
 * chi kiem phan quyen theo BAN GHI: cu dan chi huy duoc ca cua chinh minh.
 */
@Service
public class EmergencyService {

    /** Ca da dong/huy van hien tren the trang thai cua cu dan them chung nay (spec muc 5). */
    static final Duration HIEN_SAU_KHI_DONG = Duration.ofMinutes(30);

    // NEW truoc ACKNOWLEDGED, trong cung nhom thi ca cho lau nhat truoc: bao ve xu ly tu tren xuong.
    private static final Comparator<Emergency> UU_TIEN = Comparator
            .comparing((Emergency e) -> e.getStatus() == EmergencyStatus.NEW ? 0 : 1)
            .thenComparing(Emergency::getCreatedAt);

    private final EmergencyRepository emergencies;
    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final OutboxRecorder outbox;

    EmergencyService(EmergencyRepository emergencies, ResidentRepository residents,
                     ApartmentRepository apartments, OutboxRecorder outbox) {
        this.emergencies = emergencies;
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
    }

    @Transactional
    public EmergencyResponse raise(UUID userId, CreateEmergencyRequest req) {
        // Can ho tra tu ho so theo X-User-Id, KHONG tu than request: bao ve se chay toi dung
        // cho nay, client gui sai la dieu nguoi toi sai noi.
        Resident resident = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "tai khoan chua gan voi ho so cu dan"));
        if (!"ACTIVE".equals(resident.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ho so cu dan khong con hieu luc");
        }
        if (emergencies.existsByReporterUserIdAndStatusIn(userId, EmergencyStatus.OPEN)) {
            throw new ApiException(HttpStatus.CONFLICT, "ban dang co mot ca khan cap chua xu ly xong");
        }
        Short floor = apartments.findByCode(resident.getApartmentCode())
                .map(Apartment::getFloor).orElse(null);

        Emergency e = new Emergency(req.type(), req.note(), resident.getApartmentCode(),
                resident.getBlock(), floor, userId, resident.getFullName(), resident.getPhone());
        // saveAndFlush: de partial unique index no NGAY trong transaction nay neu hai request
        // song song cung lot qua kiem tra o tren -> ApiExceptionHandler doi thanh 409.
        emergencies.saveAndFlush(e);
        outbox.record(EmergencyEvent.raised(e));
        return EmergencyResponse.from(e);
    }

    @Transactional(readOnly = true)
    public Optional<EmergencyResponse> current(UUID userId) {
        return emergencies.findFirstByReporterUserIdOrderByCreatedAtDesc(userId)
                .filter(e -> stillVisible(e, Instant.now()))
                .map(EmergencyResponse::from);
    }

    static boolean stillVisible(Emergency e, Instant now) {
        if (EmergencyStatus.OPEN.contains(e.getStatus())) {
            return true;
        }
        Instant closedAt = e.getStatus() == EmergencyStatus.RESOLVED ? e.getResolvedAt() : e.getCancelledAt();
        return closedAt != null && closedAt.plus(HIEN_SAU_KHI_DONG).isAfter(now);
    }

    @Transactional
    public EmergencyResponse cancel(UUID id, UUID userId) {
        Emergency e = lockOrNotFound(id);
        // Ca cua nguoi khac tra 404 chu khong 403: khong cho do id ca cua can khac.
        if (!e.getReporterUserId().equals(userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ca khan cap");
        }
        e.cancel();
        outbox.record(EmergencyEvent.cancelled(e));
        return EmergencyResponse.from(e);
    }

    @Transactional(readOnly = true)
    public List<EmergencyResponse> active() {
        return emergencies.findAllByStatusIn(EmergencyStatus.OPEN).stream()
                .sorted(UU_TIEN)
                .map(EmergencyResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<EmergencyResponse> history(EmergencyStatus status, Integer page, Integer size) {
        var pageable = Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Emergency> result = status == null
                ? emergencies.findAllBy(pageable)
                : emergencies.findAllByStatus(status, pageable);
        return PageResponse.from(result, EmergencyResponse::from);
    }

    @Transactional
    public EmergencyResponse acknowledge(UUID id, UUID guardId) {
        Emergency e = lockOrNotFound(id);
        e.acknowledge(guardId);
        outbox.record(EmergencyEvent.acknowledged(e));
        return EmergencyResponse.from(e);
    }

    @Transactional
    public EmergencyResponse resolve(UUID id, UUID guardId, String note) {
        Emergency e = lockOrNotFound(id);
        e.resolve(guardId, note);
        outbox.record(EmergencyEvent.resolved(e));
        return EmergencyResponse.from(e);
    }

    private Emergency lockOrNotFound(UUID id) {
        return emergencies.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ca khan cap"));
    }
}
