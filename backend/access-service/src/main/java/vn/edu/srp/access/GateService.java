package vn.edu.srp.access;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Cau hinh cong ra vao (plan 2026-10-19 cong-ra-vao): ten, bo cua va camera quet mat o mot cho.
 *
 * <p>Gan cua vao cong = duyet cua: cua thanh HOAT_DONG va mang ten cong. Cua bi go khoi cong
 * (doi cua / xoa cong) giu nguyen trang thai, chi het gan cong.
 */
@Service
public class GateService {

    private static final Set<String> LOAI = Set.of(GateCamera.KIOSK, GateCamera.RTSP);
    private static final Set<String> CHIEU = Set.of("IN", "OUT");

    private final GateRepository gates;
    private final GateCameraRepository cameras;
    private final DoorDeviceRepository doors;
    private final ApplicationEventPublisher publisher;

    GateService(GateRepository gates, GateCameraRepository cameras, DoorDeviceRepository doors,
                ApplicationEventPublisher publisher) {
        this.gates = gates;
        this.cameras = cameras;
        this.doors = doors;
        this.publisher = publisher;
    }

    @Transactional(readOnly = true)
    public List<AccessDto.GateResponse> danhSach() {
        List<Gate> ds = gates.findAllByOrderByTenAsc();
        if (ds.isEmpty()) return List.of();
        Map<UUID, List<GateCamera>> camTheoCong = cameras.findByGateIdIn(ds.stream().map(Gate::getId).toList()).stream()
                .sorted(Comparator.comparing(GateCamera::getTaoLuc))
                .collect(Collectors.groupingBy(GateCamera::getGateId));
        Map<UUID, DoorDevice> cua = doors.findAllById(ds.stream().map(Gate::getDoorId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(DoorDevice::getId, Function.identity()));
        return ds.stream()
                .map(g -> dto(g, g.getDoorId() == null ? null : cua.get(g.getDoorId()),
                        camTheoCong.getOrDefault(g.getId(), List.of())))
                .toList();
    }

    @Transactional
    public AccessDto.GateResponse tao(AccessDto.GateRequest req) {
        String ten = tenCong(req.ten());
        if (gates.findByTenIgnoreCase(ten).isPresent()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "tên cổng đã tồn tại");
        }
        DoorDevice cua = kiemTraCua(req.doorId(), null);
        List<CameraHopLe> ds = kiemTraCamera(req.cameras());
        Instant now = Instant.now();
        Gate g = gates.save(new Gate(ten, MaCong.sinh(ten, gates::existsByMa), req.doorId(), now));
        List<GateCamera> cams = new ArrayList<>();
        for (CameraHopLe c : ds) {
            cams.add(new GateCamera(g.getId(), c.ten(), c.loai(), urlLuu(c, null), c.direction(), now));
        }
        cameras.saveAll(cams);
        return luuXong(g, cua, null, cams, now);
    }

    /**
     * Thay TOAN BO: camera co id cua cong nay thi sua, khong co id (hoac id la) thi tao, camera
     * cu khong con trong danh sach thi xoa. ma cong khong doi.
     */
    @Transactional
    public AccessDto.GateResponse capNhat(UUID id, AccessDto.GateRequest req) {
        Gate g = tim(id);
        String ten = tenCong(req.ten());
        if (gates.findByTenIgnoreCase(ten).filter(o -> !o.getId().equals(id)).isPresent()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "tên cổng đã tồn tại");
        }
        DoorDevice cua = kiemTraCua(req.doorId(), id);
        List<CameraHopLe> ds = kiemTraCamera(req.cameras());
        Instant now = Instant.now();
        UUID cuaCu = g.getDoorId();

        Map<UUID, GateCamera> cu = new LinkedHashMap<>();
        cameras.findByGateIdOrderByTaoLucAsc(id).forEach(c -> cu.put(c.getId(), c));
        List<GateCamera> cams = new ArrayList<>();
        for (CameraHopLe c : ds) {
            GateCamera old = c.id() == null ? null : cu.remove(c.id());
            if (old != null) {
                old.capNhat(c.ten(), c.loai(), urlLuu(c, old.getRtspUrl()), c.direction());
                cams.add(old);
            } else {
                cams.add(new GateCamera(id, c.ten(), c.loai(), urlLuu(c, null), c.direction(), now));
            }
        }
        cameras.deleteAll(cu.values());
        cameras.saveAll(cams);
        g.capNhat(ten, req.doorId(), now);
        gates.save(g);
        return luuXong(g, cua, cuaCu, cams, now);
    }

    @Transactional
    public void xoa(UUID id) {
        Gate g = tim(id);
        cameras.deleteAll(cameras.findByGateIdOrderByTaoLucAsc(id));
        gates.delete(g);
        if (g.getDoorId() != null) {
            doors.findById(g.getDoorId()).ifPresent(d -> publisher.publishEvent(new DoorChanged(DoorService.dto(d, List.of()))));
        }
    }

    /** Duyet cua vua gan + bao cua bi go ra (danh sach camera cua no vua rong). */
    private AccessDto.GateResponse luuXong(Gate g, DoorDevice cua, UUID cuaCu, List<GateCamera> cams, Instant now) {
        List<String> tenCam = cams.stream().map(GateCamera::getTen).toList();
        if (cua != null) {
            cua.doiTenVaTrangThai(g.getTen(), DoorDevice.HOAT_DONG, now);
            doors.save(cua);
            publisher.publishEvent(new DoorChanged(DoorService.dto(cua, tenCam)));
        }
        if (cuaCu != null && !cuaCu.equals(g.getDoorId())) {
            doors.findById(cuaCu).ifPresent(d -> publisher.publishEvent(new DoorChanged(DoorService.dto(d, List.of()))));
        }
        return dto(g, cua, cams);
    }

    private DoorDevice kiemTraCua(UUID doorId, UUID gateId) {
        if (doorId == null) return null;
        DoorDevice d = doors.findById(doorId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.BAD_REQUEST, "không tìm thấy cửa"));
        if (DoorDevice.VO_HIEU.equals(d.getTrangThai())) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "cửa đã bị vô hiệu");
        }
        if (gates.findByDoorId(doorId).filter(o -> !o.getId().equals(gateId)).isPresent()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "cửa đã gắn với cổng khác");
        }
        return d;
    }

    private List<CameraHopLe> kiemTraCamera(List<AccessDto.GateCameraRequest> ds) {
        if (ds == null) return List.of();
        List<CameraHopLe> ra = new ArrayList<>();
        for (AccessDto.GateCameraRequest c : ds) {
            if (c == null) continue;
            String ten = sach(c.ten());
            if (ten == null) throw new AccessApiException(HttpStatus.BAD_REQUEST, "tên camera không được để trống");
            String loai = c.loai() == null ? null : c.loai().trim().toUpperCase(Locale.ROOT);
            if (!LOAI.contains(loai)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "loại camera không hợp lệ");
            String chieu = c.direction() == null ? null : c.direction().trim().toUpperCase(Locale.ROOT);
            if (!CHIEU.contains(chieu)) {
                throw new AccessApiException(HttpStatus.BAD_REQUEST, "chiều ra/vào của camera không hợp lệ");
            }
            String url = GateCamera.RTSP.equals(loai) ? sach(c.rtspUrl()) : null;
            if (GateCamera.RTSP.equals(loai) && (url == null || !url.startsWith("rtsp://"))) {
                throw new AccessApiException(HttpStatus.BAD_REQUEST, "camera IP cần URL bắt đầu bằng rtsp://");
            }
            ra.add(new CameraHopLe(c.id(), ten, loai, url, chieu));
        }
        return ra;
    }

    /** URL co *** thi lay lai mat khau cua CHINH camera do; khong co mat khau cu de lay thi 400. */
    private static String urlLuu(CameraHopLe c, String urlCu) {
        if (c.rtspUrl() == null) return null;
        String url = RtspUrls.giuMatKhau(c.rtspUrl(), urlCu);
        if (RtspUrls.conChe(url)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "cần nhập mật khẩu cho camera " + c.ten());
        }
        return url;
    }

    private Gate tim(UUID id) {
        return gates.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy cổng"));
    }

    private static String tenCong(String ten) {
        String t = sach(ten);
        if (t == null) throw new AccessApiException(HttpStatus.BAD_REQUEST, "tên cổng không được để trống");
        if (t.length() > 120) throw new AccessApiException(HttpStatus.BAD_REQUEST, "tên cổng tối đa 120 ký tự");
        return t;
    }

    private static AccessDto.GateResponse dto(Gate g, DoorDevice cua, List<GateCamera> cams) {
        List<String> tenCam = cams.stream().map(GateCamera::getTen).toList();
        return new AccessDto.GateResponse(g.getId(), g.getTen(), g.getMa(),
                cua == null ? null : DoorService.dto(cua, tenCam),
                cams.stream().map(GateService::camDto).toList());
    }

    private static AccessDto.GateCameraResponse camDto(GateCamera c) {
        return new AccessDto.GateCameraResponse(c.getId(), c.getTen(), c.getLoai(),
                GateCamera.RTSP.equals(c.getLoai()) ? RtspUrls.che(c.getRtspUrl()) : null,
                c.getDirection(), c.isTrucTuyen(), c.getKhungCuoiLuc());
    }

    private static String sach(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private record CameraHopLe(UUID id, String ten, String loai, String rtspUrl, String direction) { }
}
