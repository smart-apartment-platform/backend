package vn.edu.srp.access.patrol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.AccessApiException;
import vn.edu.srp.access.SuCoDangMo;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ban giao ca (spec Q4). Noi dung chup lai luc giao va luu JSON; o nhan (ngay + ca ke tiep cung
 * khu vuc) tinh luc giao. Nguoi goi luon la X-User-Id.
 */
@Service
public class BanGiaoService {

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final BanGiaoRepository banGiao;
    private final PatrolGuardService guard;
    private final SuCoDangMo suCo;
    private final CaTrucClock clock;
    private final ObjectMapper json;

    BanGiaoService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                   BanGiaoRepository banGiao, PatrolGuardService guard, SuCoDangMo suCo,
                   CaTrucClock clock, ObjectMapper json) {
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.banGiao = banGiao;
        this.guard = guard;
        this.suCo = suCo;
        this.clock = clock;
        this.json = json;
    }

    @Transactional
    public BanGiaoDto.BanGiaoView giao(UUID baoVeId, UUID phanCongId, String ghiChu) {
        PhanCong p = phanCong.findById(phanCongId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong"));
        if (!p.getBaoVeId().equals(baoVeId)) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "phan cong nay khong phai cua ban");
        }
        Map<UUID, CaTruc> caTheoId = caTheoId();
        CaTruc c = caTheoId.get(p.getCaTrucId());
        if (!clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        if (banGiao.existsByPhanCongGiaoId(p.getId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ca nay da ban giao");
        }

        List<TuanTraDto.DiemChecklist> checklist = guard.checklist(p);
        BanGiaoDto.NoiDung noiDung = new BanGiaoDto.NoiDung(
                (int) checklist.stream().filter(TuanTraDto.DiemChecklist::dangDung).count(),
                (int) checklist.stream().filter(d -> d.dangDung() && d.trangThai() != null).count(),
                checklist.stream().filter(d -> KetQuaKiemTra.VAN_DE.equals(d.trangThai()))
                        .map(d -> new BanGiaoDto.VanDe(d.ten(), d.ghiChu(), d.anhUrl())).toList(),
                suCo.danhSach().stream()
                        .map(s -> new BanGiaoDto.SuCo(s.getId(), s.getTitle(), s.getSeverity(), s.getLocation(), s.getStatus()))
                        .toList());

        PhanCong keTiep = caKeTiep(p, caTheoId);
        BanGiao bg = banGiao.save(new BanGiao(p.getId(), p.getKhuVucId(),
                keTiep == null ? null : keTiep.getNgay(),
                keTiep == null ? null : keTiep.getCaTrucId(),
                rongThanhNull(ghiChu), ghiJson(noiDung)));
        return tra(bg, p, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    @Transactional(readOnly = true)
    public BanGiaoDto.CuaToi cuaToi(UUID baoVeId) {
        LocalDate homNay = clock.homNay();
        Map<UUID, String> tenCa = PatrolTen.tenCa(ca);
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);

        List<UUID> phanCongGanDay = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay)
                .stream().map(PhanCong::getId).toList();
        List<BanGiaoDto.BanGiaoView> daGiao = traNhieu(banGiao.findByPhanCongGiaoIdIn(phanCongGanDay), tenCa, tenKhuVuc);

        List<PhanCong> cuaToi = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(1));
        Set<String> oCuaToi = cuaToi.stream().map(p -> oNhan(p.getKhuVucId(), p.getNgay(), p.getCaTrucId()))
                .collect(Collectors.toSet());
        Set<UUID> khuVucCuaToi = cuaToi.stream().map(PhanCong::getKhuVucId).collect(Collectors.toSet());
        List<BanGiao> cho = khuVucCuaToi.isEmpty() ? List.of()
                : banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(khuVucCuaToi).stream()
                        .filter(b -> b.getNhanNgay() != null
                                && oCuaToi.contains(oNhan(b.getKhuVucId(), b.getNhanNgay(), b.getNhanCaTrucId())))
                        .toList();
        return new BanGiaoDto.CuaToi(daGiao, traNhieu(cho, tenCa, tenKhuVuc));
    }

    @Transactional
    public BanGiaoDto.BanGiaoView nhan(UUID baoVeId, UUID banGiaoId) {
        BanGiao bg = banGiao.findById(banGiaoId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay bien ban ban giao"));
        if (bg.daNhan()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bien ban da duoc nhan");
        }
        LocalDate homNay = clock.homNay();
        PhanCong cuaToi = bg.getNhanNgay() == null ? null
                : phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(1)).stream()
                        .filter(p -> p.getKhuVucId().equals(bg.getKhuVucId())
                                && p.getNgay().equals(bg.getNhanNgay())
                                && p.getCaTrucId().equals(bg.getNhanCaTrucId()))
                        .findFirst().orElse(null);
        if (cuaToi == null) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ban khong phai nguoi nhan ca nay");
        }
        CaTruc c = caTheoId().get(cuaToi.getCaTrucId());
        if (!clock.dangTrongCa(cuaToi.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        if (banGiao.nhanNeuChuaNhan(bg.getId(), cuaToi.getId(), cuaToi.getBaoVeTen(), Instant.now()) == 0) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bien ban da duoc nhan");
        }
        BanGiao luu = banGiao.findById(bg.getId()).orElseThrow();
        PhanCong giao = phanCong.findById(bg.getPhanCongGiaoId()).orElse(null);
        return tra(luu, giao, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    /** chiBaoVe null = moi bien ban (ADMIN/MANAGER); khac null = chi bien ban bao ve do giao hoac nhan. */
    @Transactional(readOnly = true)
    public List<BanGiaoDto.BanGiaoView> danhSach(LocalDate from, LocalDate to, UUID chiBaoVe) {
        PatrolTen.kiemKhoangNgay(from, to);
        List<UUID> ids = phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream().map(PhanCong::getId).toList();
        if (ids.isEmpty()) return List.of();
        List<BanGiao> ds = banGiao.findByPhanCongGiaoIdIn(ids);
        if (chiBaoVe != null) {
            Map<UUID, PhanCong> pc = phanCong.findAllById(ds.stream()
                            .flatMap(b -> java.util.stream.Stream.of(b.getPhanCongGiaoId(), b.getPhanCongNhanId()))
                            .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(PhanCong::getId, Function.identity()));
            ds = ds.stream().filter(b -> laCua(pc.get(b.getPhanCongGiaoId()), chiBaoVe)
                    || laCua(pc.get(b.getPhanCongNhanId()), chiBaoVe)).toList();
        }
        return traNhieu(ds, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    // --- phu tro ----------------------------------------------------------

    /** Phan cong cung khu vuc co gio bat dau thuc som nhat SAU gio bat dau ca giao, trong 2 ngay toi. */
    private PhanCong caKeTiep(PhanCong p, Map<UUID, CaTruc> caTheoId) {
        CaTruc c = caTheoId.get(p.getCaTrucId());
        ZonedDateTime batDauGiao = clock.batDau(p.getNgay(), c.getGioBatDau());
        return phanCong.findByKhuVucIdAndNgayBetween(p.getKhuVucId(), p.getNgay(), p.getNgay().plusDays(2)).stream()
                .filter(x -> clock.batDau(x.getNgay(), caTheoId.get(x.getCaTrucId()).getGioBatDau()).isAfter(batDauGiao))
                .min(Comparator.comparing((PhanCong x) -> clock.batDau(x.getNgay(), caTheoId.get(x.getCaTrucId()).getGioBatDau())))
                .orElse(null);
    }

    private List<BanGiaoDto.BanGiaoView> traNhieu(List<BanGiao> ds, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        if (ds.isEmpty()) return List.of();
        Map<UUID, PhanCong> giao = phanCong.findAllById(ds.stream().map(BanGiao::getPhanCongGiaoId).toList()).stream()
                .collect(Collectors.toMap(PhanCong::getId, Function.identity()));
        return ds.stream()
                .sorted(Comparator.comparing(BanGiao::getGiaoLuc).reversed())
                .map(b -> tra(b, giao.get(b.getPhanCongGiaoId()), tenCa, tenKhuVuc))
                .toList();
    }

    private BanGiaoDto.BanGiaoView tra(BanGiao b, PhanCong giao, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        return new BanGiaoDto.BanGiaoView(b.getId(), b.getPhanCongGiaoId(),
                giao == null ? null : giao.getNgay(),
                giao == null ? null : tenCa.get(giao.getCaTrucId()),
                tenKhuVuc.get(b.getKhuVucId()),
                giao == null ? null : giao.getBaoVeTen(),
                b.getGhiChu(), b.getGiaoLuc(),
                b.getNhanNgay(), b.getNhanCaTrucId() == null ? null : tenCa.get(b.getNhanCaTrucId()),
                b.getNguoiNhanTen(), b.getNhanLuc(), docJson(b.getNoiDung()));
    }

    private Map<UUID, CaTruc> caTheoId() {
        return ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));
    }

    private static boolean laCua(PhanCong p, UUID baoVeId) {
        return p != null && p.getBaoVeId().equals(baoVeId);
    }

    private static String oNhan(UUID khuVucId, LocalDate ngay, UUID caTrucId) {
        return khuVucId + "|" + ngay + "|" + caTrucId;
    }

    private String ghiJson(BanGiaoDto.NoiDung noiDung) {
        try {
            return json.writeValueAsString(noiDung);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("khong ghi duoc noi dung ban giao", e);
        }
    }

    private BanGiaoDto.NoiDung docJson(String s) {
        try {
            return json.readValue(s, BanGiaoDto.NoiDung.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("khong doc duoc noi dung ban giao", e);
        }
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
