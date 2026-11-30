package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;
import vn.edu.srp.residence.entity.ServiceRequestAttachment;
import vn.edu.srp.residence.repository.ServiceRequestAttachmentRepository;
import vn.edu.srp.residence.entity.ServiceRequestHistory;
import vn.edu.srp.residence.repository.ServiceRequestHistoryRepository;

/** V30__phan_anh_chi_tiet.sql tren Postgres THAT (ddl-auto=validate). Moi test tu rollback. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ServiceRequestPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "residence_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "residence_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "residence");
        registry.add("spring.flyway.default-schema", () -> "residence");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "residence");
        // SQL tho trong test khong ghi schema. May dev chay bang residence_user (search_path = residence
        // do init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO residence");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired ResidentServiceRequestRepository requests;
    @Autowired ServiceRequestAttachmentRepository attachments;
    @Autowired ServiceRequestHistoryRepository history;
    @Autowired JdbcTemplate jdbc;

    @Test
    void luuYeuCauKemDinhKemLichSuVaDanhGia() {
        ResidentServiceRequest r = requests.saveAndFlush(
                new ResidentServiceRequest(UUID.randomUUID(), "A1-101", "Rò nước", "NUOC", null));
        attachments.save(new ServiceRequestAttachment(r.getId(), "/api/v1/residence/files/a.jpg", "IMAGE", 0));
        history.save(new ServiceRequestHistory(r.getId(), "NEW", null, r.getUserId(), "RESIDENT"));
        r.setStatus("DONE");
        r.rate(5, "tot");
        requests.flush(); attachments.flush(); history.flush();

        assertThat(attachments.findAllByRequestIdInOrderBySortOrderAsc(List.of(r.getId()))).hasSize(1);
        assertThat(history.findAllByRequestIdInOrderByCreatedAtAsc(List.of(r.getId()))).hasSize(1);
        assertThat(requests.findById(r.getId()).orElseThrow().getRating()).isEqualTo((short) 5);
    }

    @Test
    void danhGiaNgoaiKhoang1Den5BiCheckChan() {
        ResidentServiceRequest r = requests.saveAndFlush(
                new ResidentServiceRequest(UUID.randomUUID(), "A1-101", "t", "KHAC", null));
        assertThatThrownBy(() -> jdbc.update("UPDATE resident_service_request SET rating = 6 WHERE id = ?", r.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void xoaYeuCauXoaLuonDinhKemVaLichSu() {
        ResidentServiceRequest r = requests.saveAndFlush(
                new ResidentServiceRequest(UUID.randomUUID(), "A1-101", "t", "KHAC", null));
        attachments.saveAndFlush(new ServiceRequestAttachment(r.getId(), "/api/v1/residence/files/a.mp4", "VIDEO", 0));
        history.saveAndFlush(new ServiceRequestHistory(r.getId(), "NEW", null, null, null));

        jdbc.update("DELETE FROM resident_service_request WHERE id = ?", r.getId());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM resident_service_request_attachment WHERE request_id = ?",
                Integer.class, r.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resident_service_request_history WHERE request_id = ?",
                Integer.class, r.getId())).isZero();
    }
}
