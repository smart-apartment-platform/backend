package vn.edu.srp.access.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.exception.AccessApiException;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import vn.edu.srp.access.repository.BanGiaoRepository;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.entity.KetQuaKiemTra;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.dto.PatrolDto;
import vn.edu.srp.access.util.PatrolTen;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Nghiep vu cua bao ve (spec 2026-10-20 Q1-Q2). Nguoi goi luon la X-User-Id do gateway dat —
 * KHONG bao gio lay bao ve tu body.
 */
@Service
public class PatrolGuardService {

    /**
     * Chi nhan anh da tai len qua FileController cua residence-service: no luu <UUID><duoi goc>
     * va tra /api/v1/residence/files/<ten do>. Chi nhan duoi anh de khong luu duoc .html/.svg.
     */
    static final Pattern ANH_HOP_LE = Pattern.compile(
            "^/api/v1/residence/files/[A-Za-z0-9-]+\\.(jpe?g|png|webp|heic|heif)$", Pattern.CASE_INSENSITIVE);

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final DiemKiemTraRepository diem;
    private final KetQuaKiemTraRepository ketQua;
    private final CaTrucClock clock;
    private final BanGiaoRepository banGiao;

    PatrolGuardService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                       DiemKiemTraRepository diem, KetQuaKiemTraRepository ketQua, CaTrucClock clock,
                       BanGiaoRepository banGiao) {
        this.banGiao = banGiao;
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.diem = diem;
        this.ketQua = ketQua;
        this.clock = clock;
    }

    /**
     * Phan cong dang trong ca (Q1) cua bao ve; khong co thi phan cong sap toi gan nhat trong 7
     * ngay (chi xem). Xet tu HOM QUA vi ca dem bat dau hom qua van co the dang chay.
     */
    @Transactional(readOnly = true)
    public TuanTraDto.CaHienTai hienTai(UUID baoVeId) {
        LocalDate homNay = clock.homNay();
        List<PhanCong> ds = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(7));
        Map<UUID, CaTruc> caTheoId = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));

        // Hai ca co the cung nam trong khoang du (giao ca): chon theo gio bat dau thuc, khong theo thu tu danh sach.
        ZonedDateTime bayGio = clock.bayGio();
        PhanCong dangTruc = null;
        ZonedDateTime batDauDangTruc = null;
        PhanCong sapToi = null;
        ZonedDateTime batDauSapToi = null;
        for (PhanCong p : ds) {
            CaTruc c = caTheoId.get(p.getCaTrucId());
            ZonedDateTime batDau = clock.batDau(p.getNgay(), c.getGioBatDau());
            if (clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
                // Muon nhat nhung chua toi gio bat dau; ca chua bat dau (chi nam trong du) chi la du phong.
                if (dangTruc == null || uuTienDangTruc(batDau, batDauDangTruc, bayGio)) {
                    dangTruc = p;
                    batDauDangTruc = batDau;
                }
            } else if (batDau.isAfter(bayGio) && (sapToi == null || batDau.isBefore(batDauSapToi))) {
                sapToi = p;
                batDauSapToi = batDau;
            }
        }
        PhanCong chon = dangTruc != null ? dangTruc : sapToi;
        if (chon == null) {
            return new TuanTraDto.CaHienTai(null, false, null, null, 0, 0, List.of(), false);
        }
        CaTruc c = caTheoId.get(chon.getCaTrucId());
        List<TuanTraDto.DiemChecklist> checklist = checklist(chon);
        int tong = (int) checklist.stream().filter(TuanTraDto.DiemChecklist::dangDung).count();
        int daKiemTra = (int) checklist.stream().filter(d -> d.dangDung() && d.trangThai() != null).count();
        return new TuanTraDto.CaHienTai(
                PatrolTen.tra(chon, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc)),
                dangTruc != null,
                clock.batDau(chon.getNgay(), c.getGioBatDau()).toOffsetDateTime(),
                clock.ketThuc(chon.getNgay(), c.getGioBatDau(), c.getGioKetThuc()).toOffsetDateTime(),
                tong, daKiemTra, checklist, banGiao.existsByPhanCongGiaoId(chon.getId()));
    }

    /** Ca da bat dau (khong sau bayGio) thang ca chua bat dau; cung loai thi ca bat dau muon hon thang. */
    private static boolean uuTienDangTruc(ZonedDateTime moi, ZonedDateTime hienTai, ZonedDateTime bayGio) {
        boolean moiDaBatDau = !moi.isAfter(bayGio);
        boolean hienTaiDaBatDau = !hienTai.isAfter(bayGio);
        if (moiDaBatDau != hienTaiDaBatDau) return moiDaBatDau;
        return moiDaBatDau ? moi.isAfter(hienTai) : moi.isBefore(hienTai);
    }

    @Transactional(readOnly = true)
    public List<PatrolDto.PhanCongResponse> lichCuaToi(UUID baoVeId, LocalDate from, LocalDate to) {
        PatrolTen.kiemKhoangNgay(from, to);
        Map<UUID, String> tenCa = PatrolTen.tenCa(ca);
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);
        return phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, from, to).stream()
                .map(p -> PatrolTen.tra(p, tenCa, tenKhuVuc)).toList();
    }

    @Transactional
    public TuanTraDto.DiemChecklist danhDau(UUID baoVeId, UUID phanCongId, UUID diemId, TuanTraDto.DanhDauRequest req) {
        PhanCong p = phanCong.findById(phanCongId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong"));
        if (!p.getBaoVeId().equals(baoVeId)) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "phan cong nay khong phai cua ban");
        }
        CaTruc c = ca.findById(p.getCaTrucId())
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay ca truc"));
        if (!clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        DiemKiemTra d = diem.findById(diemId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay diem kiem tra"));
        if (!d.getKhuVucId().equals(p.getKhuVucId()) || !d.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "diem kiem tra khong thuoc khu vuc cua ca nay");
        }
        if (banGiao.existsByPhanCongGiaoId(p.getId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ca da ban giao, khong sua ket qua tuan tra");
        }
        String ghiChu = rongThanhNull(req.ghiChu());
        String anh = rongThanhNull(req.anhUrl());
        if (KetQuaKiemTra.VAN_DE.equals(req.trangThai()) && (ghiChu == null || anh == null)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "co van de thi phai ghi chu va chup anh");
        }
        if (anh != null && !ANH_HOP_LE.matcher(anh).matches()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "anh phai duoc tai len qua he thong");
        }
        KetQuaKiemTra kq = ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), d.getId())
                .map(cu -> { cu.capNhat(req.trangThai(), ghiChu, anh); return cu; })
                .orElseGet(() -> new KetQuaKiemTra(p.getId(), d.getId(), req.trangThai(), ghiChu, anh));
        return traDiem(d, ketQua.save(kq));
    }

    /** Diem dang dung cua khu vuc, cong diem da tat nhung da co ket qua trong phan cong nay. */
    List<TuanTraDto.DiemChecklist> checklist(PhanCong p) {
        Map<UUID, KetQuaKiemTra> kqTheoDiem = ketQua.findByPhanCongId(p.getId()).stream()
                .collect(Collectors.toMap(KetQuaKiemTra::getDiemKiemTraId, Function.identity()));
        return diem.findByKhuVucIdOrderByThuTuAscTenAsc(p.getKhuVucId()).stream()
                .filter(d -> d.isDangDung() || kqTheoDiem.containsKey(d.getId()))
                .map(d -> traDiem(d, kqTheoDiem.get(d.getId())))
                .toList();
    }

    private static TuanTraDto.DiemChecklist traDiem(DiemKiemTra d, KetQuaKiemTra kq) {
        return new TuanTraDto.DiemChecklist(d.getId(), d.getTen(), d.getHuongDan(), d.getThuTu(), d.isDangDung(),
                kq == null ? null : kq.getTrangThai(),
                kq == null ? null : kq.getGhiChu(),
                kq == null ? null : kq.getAnhUrl(),
                kq == null ? null : kq.getKiemTraLuc());
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
