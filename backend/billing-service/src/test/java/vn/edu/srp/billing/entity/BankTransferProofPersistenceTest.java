package vn.edu.srp.billing.entity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.controller.BankTransferProofController;
import vn.edu.srp.billing.service.BankTransferProofService;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.repository.ResidentReadRepository;
import vn.edu.srp.billing.service.ResidentService;

/** Real HTTP controller -> service -> PostgreSQL, no payment provider and no money transfer. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BankTransferProofService.class, ResidentService.class})
class BankTransferProofPersistenceTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USER", "billing_user"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev"));
        r.add("spring.flyway.schemas", () -> "billing");
        r.add("spring.flyway.default-schema", () -> "billing");
        r.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "3");
    }

    @Autowired BankTransferProofService service;
    @Autowired PaymentRepository payments;
    @Autowired InvoiceRepository invoices;
    @Autowired ResidentReadRepository residents;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;
    final UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
    MockMvc http;
    Payment payment;
    byte[] png;
    String path;

    @BeforeEach
    void setup() throws Exception {
        http = MockMvcBuilders.standaloneSetup(new BankTransferProofController(service))
                .setControllerAdvice(new ApiExceptionHandler()).build();
        residents.save(new ResidentRead(owner, UUID.randomUUID(), "QA-A", "QA A", "ACTIVE"));
        residents.save(new ResidentRead(other, UUID.randomUUID(), "QA-B", "QA B", "ACTIVE"));
        Invoice invoice = invoices.saveAndFlush(new Invoice("QA-" + UUID.randomUUID().toString().substring(0, 12), "QA-A", "2026-11", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(10), 1000, null));
        payment = payments.saveAndFlush(new Payment(invoice.getId(), 1000, "BANK_TRANSFER", "PENDING", null));
        path = "/payments/bank-transfers/" + payment.getId() + "/proof";
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", output);
        png = output.toByteArray();
    }

    @Test
    void uploadReadbackPrivateAndStillPending() throws Exception {
        http.perform(multipart(path).file(new MockMultipartFile("file", "proof.png", "image/png", png))
                .header("X-User-Id", owner)).andExpect(status().isNoContent());
        em.flush(); em.clear();
        assertThat(jdbc.queryForObject("SELECT content FROM billing.bank_transfer_proof WHERE payment_id = ?", byte[].class, payment.getId())).isEqualTo(png);
        http.perform(get(path).header("X-User-Id", owner).header("X-Roles", "RESIDENT"))
                .andExpect(status().isOk()).andExpect(content().bytes(png)).andExpect(header().string("Cache-Control", "no-store"));
        http.perform(get(path).header("X-User-Id", UUID.randomUUID()).header("X-Roles", "MANAGER"))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        assertThat(jdbc.queryForObject("SELECT status FROM billing.payment WHERE id = ?", String.class, payment.getId())).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT status FROM billing.invoice WHERE id = ?", String.class, payment.getInvoiceId())).isEqualTo("UNPAID");
    }

    @Test
    void anotherApartmentCannotUpload() throws Exception {
        http.perform(multipart(path).file(new MockMultipartFile("file", "proof.png", "image/png", png))
                .header("X-User-Id", other)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.bank_transfer_proof WHERE payment_id = ?", Integer.class, payment.getId())).isZero();
    }

    @Test
    void anotherApartmentCannotReadEvenIfItKnowsPaymentId() throws Exception {
        service.upload(owner, payment.getId(), new MockMultipartFile("file", png));
        http.perform(get(path).header("X-User-Id", other).header("X-Roles", "RESIDENT")).andExpect(status().isNotFound());
    }

    @Test
    void invalidImageDoesNotCreateProof() throws Exception {
        http.perform(multipart(path).file(new MockMultipartFile("file", "fake.png", "image/png", "not-an-image".getBytes()))
                .header("X-User-Id", owner)).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.bank_transfer_proof WHERE payment_id = ?", Integer.class, payment.getId())).isZero();
    }

    @Test
    void oversizedImageIsRejected() throws Exception {
        http.perform(multipart(path).file(new MockMultipartFile("file", "big.png", "image/png", new byte[5 * 1024 * 1024 + 1]))
                .header("X-User-Id", owner)).andExpect(status().isBadRequest());
    }

    @Test
    void reviewedPaymentCannotChangeEvidence() throws Exception {
        payment.setStatus("FAILED"); payments.saveAndFlush(payment);
        http.perform(multipart(path).file(new MockMultipartFile("file", "proof.png", "image/png", png))
                .header("X-User-Id", owner)).andExpect(status().isConflict());
    }
}
