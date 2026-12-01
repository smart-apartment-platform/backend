package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.client.IdentityClient;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.TaoTaiKhoanRequest;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Ban quan ly tao tai khoan cho ho so cu dan da lap (cu dan moi chuyen vao, chua co chu ho de
 * moi). Tao tai khoan o identity va gan userId vao ho so trong cung mot lan goi, de ban quan ly
 * biet ket qua ngay — khong di qua UserRegisteredEvent (su kien do tao ho so MOI va bo qua khi
 * CCCD da co, de lai tai khoan khong ho so).
 */
@Service
public class ResidentAccountService {

    private final ResidentRepository residents;
    private final IdentityClient identity;
    private final OutboxRecorder outbox;

    ResidentAccountService(ResidentRepository residents, IdentityClient identity, OutboxRecorder outbox) {
        this.residents = residents;
        this.identity = identity;
        this.outbox = outbox;
    }

    /**
     * Khoa hang ho so suot luot goi identity: hai lan bam dong thoi chi mot lan tao duoc.
     * Neu identity da tao ma luu ho so loi (hiem) thi con tai khoan chua gan — chap nhan, vi
     * giu tai khoan ma khong gan van tot hon gan nham.
     */
    @Transactional
    public ResidentResponse taoTaiKhoan(UUID residentId, TaoTaiKhoanRequest req) {
        Resident r = residents.findByIdForUpdate(residentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        if (r.getUserId() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ho so nay da co tai khoan");
        }
        if (!"ACTIVE".equals(r.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "cu dan da chuyen di, khong tao tai khoan");
        }
        IdentityClient.TaiKhoan tk = identity.taoTaiKhoanCuDan(
                req.username().trim(), req.password(), r.getFullName(), r.getEmail());
        r.setUserId(tk.userId());
        r = residents.save(r);
        // billing (can ho cua toi) va identity doc userId tu su kien nay.
        outbox.record(ResidentEvent.updated(r));
        return ResidentService.toResponse(r);
    }
}
