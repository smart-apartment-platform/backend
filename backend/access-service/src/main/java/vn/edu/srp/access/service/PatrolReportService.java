package vn.edu.srp.access.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.entity.KetQuaKiemTra;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.util.PatrolTen;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Bao cao tuan tra (spec Q3): moi phan cong x moi diem — diem dang dung, cong diem da tat
 * nhung co ket qua. Diem chua kiem tra van co dong (CHUA_KIEM_TRA): "sot diem nao" la thong
 * tin chinh cua bao cao.
 */
@Service
public class PatrolReportService {

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final DiemKiemTraRepository diem;
    private final KetQuaKiemTraRepository ketQua;
    private final CaTrucClock clock;

    PatrolReportService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                        DiemKiemTraRepository diem, KetQuaKiemTraRepository ketQua, CaTrucClock clock) {
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.diem = diem;
        this.ketQua = ketQua;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TuanTraDto.BaoCao baoCao(LocalDate from, LocalDate to, UUID caTrucId, UUID khuVucId, UUID chiBaoVe) {
        PatrolTen.kiemKhoangNgay(from, to);
        Map<UUID, CaTruc> caTheoId = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);

        List<PhanCong> ds = phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream()
                .filter(p -> caTrucId == null || p.getCaTrucId().equals(caTrucId))
                .filter(p -> khuVucId == null || p.getKhuVucId().equals(khuVucId))
                .filter(p -> chiBaoVe == null || p.getBaoVeId().equals(chiBaoVe))
                .filter(p -> !chuaToiCa(p, caTheoId.get(p.getCaTrucId())))
                .sorted(Comparator.comparing(PhanCong::getNgay)
                        .thenComparing(p -> caTheoId.get(p.getCaTrucId()).getGioBatDau())
                        .thenComparing(p -> tenKhuVuc.getOrDefault(p.getKhuVucId(), ""))
                        .thenComparing(PhanCong::getBaoVeTen))
                .toList();
        if (ds.isEmpty()) {
            return new TuanTraDto.BaoCao(from, to, List.of(), List.of());
        }

        Map<UUID, List<DiemKiemTra>> diemTheoKhuVuc = diem.findByKhuVucIdIn(
                        ds.stream().map(PhanCong::getKhuVucId).collect(Collectors.toSet())).stream()
                .sorted(Comparator.comparingInt(DiemKiemTra::getThuTu).thenComparing(DiemKiemTra::getTen))
                .collect(Collectors.groupingBy(DiemKiemTra::getKhuVucId));
        Map<UUID, Map<UUID, KetQuaKiemTra>> kqTheoPhanCong = ketQua.findByPhanCongIdIn(
                        ds.stream().map(PhanCong::getId).toList()).stream()
                .collect(Collectors.groupingBy(KetQuaKiemTra::getPhanCongId,
                        Collectors.toMap(KetQuaKiemTra::getDiemKiemTraId, Function.identity())));

        List<TuanTraDto.TongHop> tongHop = new ArrayList<>();
        List<TuanTraDto.DongBaoCao> chiTiet = new ArrayList<>();
        for (PhanCong p : ds) {
            String tenCa = caTheoId.get(p.getCaTrucId()).getTen();
            String kv = tenKhuVuc.get(p.getKhuVucId());
            Map<UUID, KetQuaKiemTra> kqs = kqTheoPhanCong.getOrDefault(p.getId(), Map.of());
            int tong = 0, ok = 0, vanDe = 0;
            for (DiemKiemTra d : diemTheoKhuVuc.getOrDefault(p.getKhuVucId(), List.of())) {
                KetQuaKiemTra kq = kqs.get(d.getId());
                if (!d.isDangDung() && kq == null) continue;
                tong++;
                String trangThai = kq == null ? KetQuaKiemTra.CHUA_KIEM_TRA : kq.getTrangThai();
                if (KetQuaKiemTra.OK.equals(trangThai)) ok++;
                if (KetQuaKiemTra.VAN_DE.equals(trangThai)) vanDe++;
                chiTiet.add(new TuanTraDto.DongBaoCao(p.getId(), p.getNgay(), tenCa, kv, p.getBaoVeTen(),
                        d.getTen(), trangThai,
                        kq == null ? null : kq.getGhiChu(),
                        kq == null ? null : kq.getAnhUrl(),
                        kq == null ? null : kq.getKiemTraLuc()));
            }
            tongHop.add(new TuanTraDto.TongHop(p.getId(), p.getNgay(), tenCa, kv, p.getBaoVeTen(),
                    tong, ok + vanDe, ok, vanDe, tong - ok - vanDe));
        }
        return new TuanTraDto.BaoCao(from, to, tongHop, chiTiet);
    }

    /**
     * Ca chua toi gio thi bo khoi bao cao: dem la "chua kiem tra" se keo % hoan thanh xuong vi
     * nhung viec chua ai lam duoc. Moc = gio bat dau tru khoang du (bao ve som nhat co the cham).
     */
    private boolean chuaToiCa(PhanCong p, CaTruc c) {
        return clock.bayGio().isBefore(clock.batDau(p.getNgay(), c.getGioBatDau()).minus(clock.du()));
    }
}
