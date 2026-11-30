package vn.edu.srp.access.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.exception.AccessApiException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.access.repository.BanGiaoRepository;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.dto.PatrolDto;
import vn.edu.srp.access.util.PatrolTen;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;

/**
 * Quan tri tuan tra (spec 2026-10-20 sprint 1). "Xoa" khu vuc/diem/ca = tat (dang_dung =
 * false) de bao cao cu van dung; xoa phan cong la xoa that.
 */
@Service
public class PatrolAdminService {

    private final KhuVucRepository khuVuc;
    private final DiemKiemTraRepository diem;
    private final CaTrucRepository ca;
    private final PhanCongRepository phanCong;
    private final KetQuaKiemTraRepository ketQua;
    private final BanGiaoRepository banGiao;

    PatrolAdminService(KhuVucRepository khuVuc, DiemKiemTraRepository diem,
                       CaTrucRepository ca, PhanCongRepository phanCong, KetQuaKiemTraRepository ketQua,
                       BanGiaoRepository banGiao) {
        this.banGiao = banGiao;
        this.khuVuc = khuVuc;
        this.diem = diem;
        this.ca = ca;
        this.phanCong = phanCong;
        this.ketQua = ketQua;
    }

    // --- khu vuc ----------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.KhuVucResponse> danhSachKhuVuc() {
        return khuVuc.findAllByOrderByTenAsc().stream().map(this::traKhuVuc).toList();
    }

    @Transactional
    public PatrolDto.KhuVucResponse taoKhuVuc(PatrolDto.KhuVucRequest req) {
        String ten = req.ten().trim();
        if (khuVuc.existsByTenIgnoreCase(ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten khu vuc da ton tai");
        }
        return traKhuVuc(khuVuc.save(new KhuVuc(ten, rongThanhNull(req.moTa()))));
    }

    @Transactional
    public PatrolDto.KhuVucResponse suaKhuVuc(UUID id, PatrolDto.KhuVucRequest req) {
        KhuVuc kv = timKhuVuc(id);
        String ten = req.ten().trim();
        if (khuVuc.existsByTenIgnoreCaseAndIdNot(ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten khu vuc da ton tai");
        }
        kv.sua(ten, rongThanhNull(req.moTa()), req.dangDung() == null ? kv.isDangDung() : req.dangDung());
        return traKhuVuc(khuVuc.save(kv));
    }

    @Transactional
    public void tatKhuVuc(UUID id) {
        KhuVuc kv = timKhuVuc(id);
        kv.sua(kv.getTen(), kv.getMoTa(), false);
        khuVuc.save(kv);
    }

    // --- diem kiem tra ----------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.DiemResponse> danhSachDiem(UUID khuVucId) {
        timKhuVuc(khuVucId);
        return diem.findByKhuVucIdOrderByThuTuAscTenAsc(khuVucId).stream().map(PatrolAdminService::traDiem).toList();
    }

    @Transactional
    public PatrolDto.DiemResponse taoDiem(UUID khuVucId, PatrolDto.DiemRequest req) {
        KhuVuc kv = timKhuVuc(khuVucId);
        if (!kv.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "khu vuc da tat, bat lai truoc khi them diem");
        }
        String ten = req.ten().trim();
        if (diem.existsByKhuVucIdAndTenIgnoreCase(khuVucId, ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten diem kiem tra da ton tai trong khu vuc");
        }
        return traDiem(diem.save(new DiemKiemTra(khuVucId, ten, rongThanhNull(req.huongDan()), req.thuTu())));
    }

    @Transactional
    public PatrolDto.DiemResponse suaDiem(UUID id, PatrolDto.DiemRequest req) {
        DiemKiemTra d = timDiem(id);
        if (Boolean.TRUE.equals(req.dangDung()) && !d.isDangDung() && !timKhuVuc(d.getKhuVucId()).isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "khu vuc da tat, bat lai truoc khi bat diem");
        }
        String ten = req.ten().trim();
        if (diem.existsByKhuVucIdAndTenIgnoreCaseAndIdNot(d.getKhuVucId(), ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten diem kiem tra da ton tai trong khu vuc");
        }
        d.sua(ten, rongThanhNull(req.huongDan()), req.thuTu(),
                req.dangDung() == null ? d.isDangDung() : req.dangDung());
        return traDiem(diem.save(d));
    }

    @Transactional
    public void tatDiem(UUID id) {
        DiemKiemTra d = timDiem(id);
        d.sua(d.getTen(), d.getHuongDan(), d.getThuTu(), false);
        diem.save(d);
    }

    // --- ca truc ----------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.CaTrucResponse> danhSachCa() {
        return ca.findAllByOrderByGioBatDauAsc().stream().map(PatrolAdminService::traCa).toList();
    }

    @Transactional
    public PatrolDto.CaTrucResponse taoCa(PatrolDto.CaTrucRequest req) {
        kiemGioCa(req);
        String ten = req.ten().trim();
        if (ca.existsByTenIgnoreCase(ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten ca truc da ton tai");
        }
        return traCa(ca.save(new CaTruc(ten, req.gioBatDau(), req.gioKetThuc())));
    }

    @Transactional
    public PatrolDto.CaTrucResponse suaCa(UUID id, PatrolDto.CaTrucRequest req) {
        kiemGioCa(req);
        CaTruc c = timCa(id);
        boolean doiGio = !c.getGioBatDau().equals(req.gioBatDau()) || !c.getGioKetThuc().equals(req.gioKetThuc());
        if (doiGio && phanCong.existsByCaTrucId(id)) {
            // Doi gio ca da co lich la viet lai lich su: bao cao/ban giao cu se sai gio.
            throw new AccessApiException(HttpStatus.CONFLICT, "ca da co lich truc, tao ca moi thay vi doi gio");
        }
        String ten = req.ten().trim();
        if (ca.existsByTenIgnoreCaseAndIdNot(ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten ca truc da ton tai");
        }
        c.sua(ten, req.gioBatDau(), req.gioKetThuc(), req.dangDung() == null ? c.isDangDung() : req.dangDung());
        return traCa(ca.save(c));
    }

    @Transactional
    public void tatCa(UUID id) {
        CaTruc c = timCa(id);
        c.sua(c.getTen(), c.getGioBatDau(), c.getGioKetThuc(), false);
        ca.save(c);
    }

    // --- phan cong --------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.PhanCongResponse> lichPhanCong(LocalDate from, LocalDate to) {
        PatrolTen.kiemKhoangNgay(from, to);
        Map<UUID, String> tenKhuVuc = khuVuc.findAll().stream().collect(Collectors.toMap(KhuVuc::getId, KhuVuc::getTen));
        Map<UUID, String> tenCa = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, CaTruc::getTen));
        return phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream()
                .map(p -> new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(),
                        p.getCaTrucId(), tenCa.get(p.getCaTrucId()),
                        p.getKhuVucId(), tenKhuVuc.get(p.getKhuVucId()),
                        p.getBaoVeId(), p.getBaoVeTen()))
                .toList();
    }

    @Transactional
    public PatrolDto.PhanCongResponse phanCong(PatrolDto.PhanCongRequest req) {
        KhuVuc kv = timKhuVuc(req.khuVucId());
        CaTruc c = timCa(req.caTrucId());
        if (!kv.isDangDung() || !c.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "khu vuc hoac ca truc da tat");
        }
        if (phanCong.existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(req.ngay(), c.getId(), kv.getId(), req.baoVeId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bao ve da duoc phan cong ca nay o khu vuc nay");
        }
        if (phanCong.existsByNgayAndCaTrucIdAndBaoVeId(req.ngay(), c.getId(), req.baoVeId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bao ve da duoc phan cong khu vuc khac trong ca nay");
        }
        PhanCong p = phanCong.save(new PhanCong(req.ngay(), c.getId(), kv.getId(), req.baoVeId(), req.baoVeTen().trim()));
        return new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(), c.getId(), c.getTen(),
                kv.getId(), kv.getTen(), p.getBaoVeId(), p.getBaoVeTen());
    }

    @Transactional
    public void xoaPhanCong(UUID id) {
        if (!phanCong.existsById(id)) {
            throw new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong");
        }
        if (ketQua.existsByPhanCongId(id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "phan cong da co ket qua tuan tra, khong xoa duoc");
        }
        if (banGiao.existsByPhanCongGiaoIdOrPhanCongNhanId(id, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "phan cong da co bien ban ban giao, khong xoa duoc");
        }
        phanCong.deleteById(id);
    }

    // --- phu tro ----------------------------------------------------------

    private static void kiemGioCa(PatrolDto.CaTrucRequest req) {
        if (req.gioBatDau().equals(req.gioKetThuc())) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "gio bat dau va ket thuc ca phai khac nhau");
        }
    }

    private KhuVuc timKhuVuc(UUID id) {
        return khuVuc.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay khu vuc"));
    }

    private DiemKiemTra timDiem(UUID id) {
        return diem.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay diem kiem tra"));
    }

    private CaTruc timCa(UUID id) {
        return ca.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay ca truc"));
    }

    private PatrolDto.KhuVucResponse traKhuVuc(KhuVuc kv) {
        return new PatrolDto.KhuVucResponse(kv.getId(), kv.getTen(), kv.getMoTa(), kv.isDangDung(),
                diem.countByKhuVucIdAndDangDungTrue(kv.getId()));
    }

    private static PatrolDto.DiemResponse traDiem(DiemKiemTra d) {
        return new PatrolDto.DiemResponse(d.getId(), d.getKhuVucId(), d.getTen(), d.getHuongDan(), d.getThuTu(), d.isDangDung());
    }

    private static PatrolDto.CaTrucResponse traCa(CaTruc c) {
        return new PatrolDto.CaTrucResponse(c.getId(), c.getTen(), c.getGioBatDau(), c.getGioKetThuc(), c.quaDem(), c.isDangDung());
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
