package vn.edu.srp.access.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import vn.edu.srp.access.entity.SecurityIncident;
import vn.edu.srp.access.repository.SecurityIncidentRepository;

/**
 * Su co dang mo (OPEN/INVESTIGATING) cho bien ban ban giao ca. Cua public duy nhat ra ngoai goi
 * vn.edu.srp.access — SecurityIncidentRepository co y de package-private.
 */
@Component
public class SuCoDangMo {

    private static final List<String> DANG_MO = List.of("OPEN", "INVESTIGATING");

    private final SecurityIncidentRepository incidents;

    SuCoDangMo(SecurityIncidentRepository incidents) {
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    public List<SecurityIncident> danhSach() {
        return incidents.findByStatusInOrderByCreatedAtDesc(DANG_MO);
    }
}
