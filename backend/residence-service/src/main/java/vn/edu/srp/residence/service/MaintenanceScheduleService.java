package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.MaintenanceSchedule;
import vn.edu.srp.residence.dto.MaintenanceScheduleDto;
import vn.edu.srp.residence.repository.MaintenanceScheduleRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

@Service
public class MaintenanceScheduleService {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter GIO = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(VN);
    private static final Set<String> LOAI = Set.of("BAO_TRI", "CAT_DIEN", "CAT_NUOC", "KHAC");
    private static final Set<String> PHAM_VI = Set.of("TOAN_TOA", "TOA", "CAN_HO");
    private static final String TYPE = "LICH_BAO_TRI";

    private final MaintenanceScheduleRepository schedules;
    private final ResidentRepository residents;
    private final ResidentNotificationRepository notifications;

    MaintenanceScheduleService(MaintenanceScheduleRepository schedules, ResidentRepository residents,
                               ResidentNotificationRepository notifications) {
        this.schedules = schedules; this.residents = residents; this.notifications = notifications;
    }

    @Transactional
    public MaintenanceScheduleDto.Schedule create(UUID managerId, MaintenanceScheduleDto.Create req) {
        String loai = req.loai().trim().toUpperCase();
        String phamVi = req.phamVi().trim().toUpperCase();
        if (!LOAI.contains(loai)) throw new ApiException(HttpStatus.BAD_REQUEST, "loai lich khong hop le");
        if (!PHAM_VI.contains(phamVi)) throw new ApiException(HttpStatus.BAD_REQUEST, "pham vi khong hop le");
        if (!req.ketThuc().isAfter(req.batDau())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thoi diem ket thuc phai sau thoi diem bat dau");
        }
        String toa = text(req.toa());
        String can = text(req.apartmentCode());
        if ("TOA".equals(phamVi) && toa == null) throw new ApiException(HttpStatus.BAD_REQUEST, "pham vi toa can nhap toa");
        if ("CAN_HO".equals(phamVi)) {
            if (can == null) throw new ApiException(HttpStatus.BAD_REQUEST, "pham vi can ho can nhap ma can ho");
            if (!schedules.apartmentExists(can)) throw new ApiException(HttpStatus.BAD_REQUEST, "can ho khong ton tai");
        }
        if ("TOA".equals(phamVi)) {
            List<String> blocks = schedules.canonicalBlocks(toa);
            if (blocks.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "toa khong ton tai");
            toa = blocks.get(0);
        } else {
            toa = null;
        }
        if (!"CAN_HO".equals(phamVi)) can = null;

        MaintenanceSchedule s = schedules.save(new MaintenanceSchedule(loai, req.tieuDe().trim(), text(req.noiDung()),
                req.batDau(), req.ketThuc(), phamVi, toa, can, managerId));
        thongBao(s, "Lịch " + nhan(loai) + ": " + s.getTieuDe(),
                "Từ " + GIO.format(s.getBatDau()) + " đến " + GIO.format(s.getKetThuc()) + "."
                        + (s.getNoiDung() == null ? "" : " " + s.getNoiDung()));
        return dto(s);
    }

    @Transactional
    public MaintenanceScheduleDto.Schedule cancel(UUID id) {
        MaintenanceSchedule s = schedules.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay lich"));
        if (s.getHuyLuc() != null) throw new ApiException(HttpStatus.CONFLICT, "lich da duoc huy");
        if (s.getKetThuc().isBefore(Instant.now())) throw new ApiException(HttpStatus.CONFLICT, "lich da ket thuc, khong the huy");
        s.huy();
        thongBao(s, "Đã hủy lịch " + nhan(s.getLoai()) + ": " + s.getTieuDe(),
                "Lịch từ " + GIO.format(s.getBatDau()) + " đến " + GIO.format(s.getKetThuc()) + " đã được hủy.");
        return dto(s);
    }

    @Transactional(readOnly = true)
    public List<MaintenanceScheduleDto.Schedule> adminList() {
        return schedules.findAllByOrderByBatDauDesc().stream().map(this::dto).toList();
    }

    @Transactional(readOnly = true)
    public List<MaintenanceScheduleDto.Schedule> forResident(UUID userId) {
        Resident r = residents.findByUserId(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "chua co ho so cu dan lien ket voi tai khoan nay"));
        return schedules.findUpcomingFor(Instant.now(), r.getBlock(), r.getApartmentCode()).stream().map(this::dto).toList();
    }

    // TOAN_TOA: 1 thong bao chung; TOA: 1 thong bao rieng moi can cua toa; CAN_HO: 1 thong bao cho can.
    private void thongBao(MaintenanceSchedule s, String title, String content) {
        switch (s.getPhamVi()) {
            case "TOAN_TOA" -> notifications.save(new ResidentNotification("GENERAL", null, null, title, content, TYPE));
            case "TOA" -> notifications.saveAll(schedules.apartmentCodesOfBlock(s.getToa()).stream()
                    .map(code -> new ResidentNotification("PERSONAL", null, code, title, content, TYPE)).toList());
            default -> notifications.save(new ResidentNotification("PERSONAL", null, s.getApartmentCode(), title, content, TYPE));
        }
    }

    private static String nhan(String loai) {
        return switch (loai) {
            case "CAT_DIEN" -> "cắt điện";
            case "CAT_NUOC" -> "cắt nước";
            case "BAO_TRI" -> "bảo trì";
            default -> "thông báo";
        };
    }

    private static String text(String v) { return v == null || v.isBlank() ? null : v.trim(); }

    private MaintenanceScheduleDto.Schedule dto(MaintenanceSchedule s) {
        return new MaintenanceScheduleDto.Schedule(s.getId(), s.getLoai(), s.getTieuDe(), s.getNoiDung(), s.getBatDau(),
                s.getKetThuc(), s.getPhamVi(), s.getToa(), s.getApartmentCode(), s.getTaoLuc(), s.getHuyLuc());
    }
}
