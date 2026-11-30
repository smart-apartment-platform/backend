package vn.edu.srp.access.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.event.DoorChanged;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;
import vn.edu.srp.access.util.MaCong;
import vn.edu.srp.access.util.RtspUrls;

/**
 * Cau hinh cong ra vao (plan 2026-10-19 cong-ra-vao): ten, bo cua va camera quet mat o mot cho.
 * Moi cong toi da mot bo cua va mot camera (V11).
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
        Map<UUID, GateCamera> camTheoCong = cameras.findByGateIdIn(ds.stream().map(Gate::getId).toList()).stream()
                .collect(Collectors.toMap(GateCamera::getGateId, Function.identity(), (a, b) -> a));
        Map<UUID, DoorDevice> cua = doors.findAllById(ds.stream().map(Gate::getDoorId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(DoorDevice::getId, Function.identity()));
        return ds.stream()
                .map(g -> dto(g, g.getDoorId() == null ? null : cua.get(g.getDoorId()), camTheoCong.get(g.getId())))
                .toList();
    }

    @Transactional
    public AccessDto.GateResponse tao(AccessDto.GateRequest req) {
        String ten = tenCong(req.ten());
        if (gates.findByTenIgnoreCase(ten).isPresent()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "tên cổng đã tồn tại");
        }
        DoorDevice cua = kiemTraCua(req.doorId(), null);
        CameraHopLe c = kiemTraCamera(req.camera());
        Instant now = Instant.now();
        Gate g = gates.save(new Gate(ten, MaCong.sinh(ten, gates::existsByMa), req.doorId(), now));
        GateCamera cam = null;
        if (c != null) {
            cam = new GateCamera(g.getId(), c.ten(), c.loai(), urlLuu(c, null), c.direction(), now);
            cameras.save(cam);
        }
        return luuXong(g, cua, null, cam, now);
    }

    /**
     * camera null = xoa camera cua cong; id trung camera hien tai = sua; con lai = thay bang
     * camera moi. ma cong khong doi.
     */
    @Transactional
    public AccessDto.GateResponse capNhat(UUID id, AccessDto.GateRequest req) {
        Gate g = tim(id);
        String ten = tenCong(req.ten());
        if (gates.findByTenIgnoreCase(ten).filter(o -> !o.getId().equals(id)).isPresent()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "tên cổng đã tồn tại");
        }
        DoorDevice cua = kiemTraCua(req.doorId(), id);
        CameraHopLe c = kiemTraCamera(req.camera());
        Instant now = Instant.now();
        UUID cuaCu = g.getDoorId();

        GateCamera cu = cameras.findByGateId(id).orElse(null);
        GateCamera cam;
        if (c != null && cu != null && cu.getId().equals(c.id())) {
            cu.capNhat(c.ten(), c.loai(), urlLuu(c, cu.getRtspUrl()), c.direction());
            cameras.save(cu);
            cam = cu;
        } else {
            String url = c == null ? null : urlLuu(c, null);
            if (cu != null) {
                cameras.delete(cu);
                // Hibernate xep INSERT truoc DELETE khi flush -> phai xoa truoc, khong thi
                // camera moi dung ux_gate_camera_gate cua camera cu.
                cameras.flush();
            }
            cam = c == null ? null : new GateCamera(id, c.ten(), c.loai(), url, c.direction(), now);
            if (cam != null) cameras.save(cam);
        }
        g.capNhat(ten, req.doorId(), now);
        gates.save(g);
        return luuXong(g, cua, cuaCu, cam, now);
    }

    @Transactional
    public void xoa(UUID id) {
        Gate g = tim(id);
        cameras.findByGateId(id).ifPresent(cameras::delete);
        gates.delete(g);
        if (g.getDoorId() != null) {
            doors.findById(g.getDoorId()).ifPresent(d -> publisher.publishEvent(new DoorChanged(DoorService.dto(d, List.of()))));
        }
    }

    /** Duyet cua vua gan + bao cua bi go ra (danh sach camera cua no vua rong). */
    private AccessDto.GateResponse luuXong(Gate g, DoorDevice cua, UUID cuaCu, GateCamera cam, Instant now) {
        List<String> tenCam = cam == null ? List.of() : List.of(cam.getTen());
        if (cua != null) {
            cua.doiTenVaTrangThai(g.getTen(), DoorDevice.HOAT_DONG, now);
            doors.save(cua);
            publisher.publishEvent(new DoorChanged(DoorService.dto(cua, tenCam)));
        }
        if (cuaCu != null && !cuaCu.equals(g.getDoorId())) {
            doors.findById(cuaCu).ifPresent(d -> publisher.publishEvent(new DoorChanged(DoorService.dto(d, List.of()))));
        }
        return dto(g, cua, cam);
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

    private static CameraHopLe kiemTraCamera(AccessDto.GateCameraRequest c) {
        if (c == null) return null;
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
        return new CameraHopLe(c.id(), ten, loai, url, chieu);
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

    private static AccessDto.GateResponse dto(Gate g, DoorDevice cua, GateCamera cam) {
        List<String> tenCam = cam == null ? List.of() : List.of(cam.getTen());
        return new AccessDto.GateResponse(g.getId(), g.getTen(), g.getMa(),
                cua == null ? null : DoorService.dto(cua, tenCam),
                cam == null ? null : camDto(cam));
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
