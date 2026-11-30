package vn.edu.srp.access.dto;

import vn.edu.srp.access.entity.SecurityAlert;

import java.time.Instant;
import java.util.UUID;

/** Mot canh bao tra cho FE va day qua WebSocket. Khong lo nguoi_xu_ly (UUID noi bo). */
public record AlertResponse(UUID id, String loai, String mucDo, String dinhDanh, String tenDoiTuong,
                            String canHo, String cong, String moTa, UUID accessEventId, int soLan,
                            Instant lanDau, Instant lanCuoi, String trangThai, UUID incidentId,
                            Instant xuLyLuc, String ghiChu) {

    public static AlertResponse from(SecurityAlert a) {
        return new AlertResponse(a.getId(), a.getLoai(), a.getMucDo(), a.getDinhDanh(), a.getTenDoiTuong(),
                a.getCanHo(), a.getCong(), a.getMoTa(), a.getAccessEventId(), a.getSoLan(),
                a.getLanDau(), a.getLanCuoi(), a.getTrangThai(), a.getIncidentId(),
                a.getXuLyLuc(), a.getGhiChu());
    }
}
