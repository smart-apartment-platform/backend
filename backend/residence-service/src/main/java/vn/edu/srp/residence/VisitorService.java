package vn.edu.srp.residence;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Nghiep vu dang ky va huy luot khach tham (spec muc 2.1, 6.1).
 *
 * <p>Chi phu trach NUA DAU cua khach thăm: ai moi, moi ai, tham can nao, hieu luc tu luc
 * nao. Quet ma o cong va ghi vao/ra thuoc access-service (task sau) — o day KHONG duoc
 * dong bo cot "da dung": ban da sua dung con bug nay o apartment.status (spec muc 2.2).
 */
@Service
public class VisitorService {

    private static final String BANG_CHU = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom NGAU_NHIEN = new SecureRandom();

    private final VisitorRepository visitors;
    private final ResidentRepository residents;
    private final OutboxRecorder outbox;

    VisitorService(VisitorRepository visitors, ResidentRepository residents, OutboxRecorder outbox) {
        this.visitors = visitors;
        this.residents = residents;
        this.outbox = outbox;
    }

    /**
     * @param vaiTro chuoi tu header {@code X-Roles}. Mot duong dan, hai duong xu ly: KHONG
     *               bao gio doc apartmentCode tu than request cho nhanh RESIDENT (spec 6.1).
     * @param userId ID tai khoan tu header {@code X-User-Id}; null khi bao ve/quan ly goi.
     */
    @Transactional
    public VisitorResponse dangKy(CreateVisitorRequest req, String vaiTro, UUID userId) {
        List<String> vaiTros = docVaiTro(vaiTro);
        boolean laBaoVeHayQuanLy = vaiTros.contains("MANAGER") || vaiTros.contains("SECURITY");

        String apartmentCode;
        UUID nguoiMoiId;
        String taoBoi;

        if (laBaoVeHayQuanLy) {
            // Vang lai do bao ve/quan ly tao truc tiep tai cong: khong co "nguoi moi" trong
            // he thong, va apartmentCode la thu DUY NHAT cho biet khach den tham can nao.
            if (req.apartmentCode() == null || req.apartmentCode().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "thieu ma can ho");
            }
            apartmentCode = req.apartmentCode();
            nguoiMoiId = null;
            taoBoi = "BAO_VE";
        } else if (vaiTros.contains("RESIDENT")) {
            // apartmentCode trong than KHONG duoc tin: tra tu ho so cu dan theo X-User-Id.
            // Neu tin than request, nguoi o A1-101 dang ky duoc khach vao B2-305 — gateway
            // khong chan noi vi no khong doc than request.
            Resident cuDan = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            apartmentCode = cuDan.getApartmentCode();
            nguoiMoiId = cuDan.getId();
            taoBoi = "CU_DAN";
        } else {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen dang ky khach");
        }

        Visitor v = new Visitor(sinhMa(), req.hoTen(), req.soDienThoai(), req.bienSoXe(),
                apartmentCode, nguoiMoiId, taoBoi, req.hieuLucTu(), req.hieuLucDen(), req.ghiChu());
        luuVoiMaDuyNhat(v);

        // Cung transaction voi INSERT o tren — diem cot loi cua Outbox Pattern.
        outbox.record(VisitorEvent.daMoi(v));
        return toResponse(v);
    }

    /**
     * @param vaiTro chuoi tu header {@code X-Roles}.
     * @param userId ID tai khoan tu header {@code X-User-Id}, dung de doi chieu quyen so huu
     *               khi nguoi goi khong phai MANAGER.
     */
    @Transactional
    public void huy(UUID id, String vaiTro, UUID userId) {
        Visitor v = visitors.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        if (!docVaiTro(vaiTro).contains("MANAGER")) {
            // RESIDENT chi huy duoc luot CUA CHINH MINH. Kiem "co phai RESIDENT" ma khong
            // kiem "co phai luot cua minh" thi ai cung huy duoc ma cua nguoi khac — mot kieu
            // pha hoai im lang, nan nhan chi biet khi bi chan o cong.
            Resident cuDan = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            if (!cuDan.getId().equals(v.getNguoiMoiId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "khong duoc huy luot tham cua nguoi khac");
            }
        }

        v.setTrangThai("DA_HUY");
        outbox.record(VisitorEvent.daHuy(v));
    }

    /**
     * Ma doan duoc la ma vao duoc toa nha — nen dung SecureRandom, khong phai Random.
     * Bang chu bo 0 O 1 I L: bao ve go tay tu man hinh dien thoai cua khach, nham mot
     * ky tu la khach bi chan oan ngay truoc mat.
     */
    private static String sinhMa() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(BANG_CHU.charAt(NGAU_NHIEN.nextInt(BANG_CHU.length())));
        }
        return sb.toString();
    }

    /**
     * Trung ma UNIQUE(ma) co xac suat gan bang khong (khong gian 32^12) nhung khong phai
     * KHONG THE — bat DataIntegrityViolationException roi sinh lai, toi da 3 lan, thay vi
     * de cu dan nhan 500 vo co vi mot lan trung hiem hoi.
     */
    private void luuVoiMaDuyNhat(Visitor v) {
        for (int lan = 1; lan <= 3; lan++) {
            try {
                visitors.saveAndFlush(v);
                return;
            } catch (DataIntegrityViolationException e) {
                if (lan == 3) {
                    throw e;
                }
                v.doiMa(sinhMa());
            }
        }
    }

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static VisitorResponse toResponse(Visitor v) {
        return new VisitorResponse(v.getId(), v.getMa(), v.getHoTen(), v.getSoDienThoai(),
                v.getBienSoXe(), v.getApartmentCode(), v.getTaoBoi(), v.getHieuLucTu(),
                v.getHieuLucDen(), v.getTrangThai(), v.getGhiChu());
    }
}
