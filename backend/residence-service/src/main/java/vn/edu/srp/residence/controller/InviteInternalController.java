package vn.edu.srp.residence.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import vn.edu.srp.residence.service.HouseholdInviteService;

/**
 * identity-service goi truc tiep (khong qua gateway) truoc khi luu tai khoan dang ky bang
 * ma moi. Gateway chan toan bo /resident/internal/**.
 */
@RestController
@RequestMapping("/resident/internal/invites")
public class InviteInternalController {

    public record KiemTraRequest(String code, LocalDate ngaySinh) { }

    /** lyDo null khi hopLe. */
    public record KiemTraResponse(boolean hopLe, String lyDo) { }

    private final HouseholdInviteService invites;

    InviteInternalController(HouseholdInviteService invites) {
        this.invites = invites;
    }

    @PostMapping("/kiem-tra")
    KiemTraResponse kiemTra(@RequestBody KiemTraRequest req) {
        String lyDo = invites.kiemTra(req.code(), req.ngaySinh());
        return new KiemTraResponse(lyDo == null, lyDo);
    }
}
