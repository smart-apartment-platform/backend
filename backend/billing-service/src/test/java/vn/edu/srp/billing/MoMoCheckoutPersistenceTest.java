package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.billing.dto.UpdateInvoiceRequest;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Kiem chung ranh gioi TRANSACTION cua luong tao don MoMo tren Postgres THAT.
 *
 * <p>Vi sao khong the dung mock: bat bien trung tam cua ca luong nay — "loi goi ra MoMo nam
 * NGOAI transaction, nen MoMo loi thi hang Payment PENDING VAN CON de IPN ve sau con khop" —
 * la mot dac tinh cua ranh gioi transaction, khong phai cua logic Java. Voi repository mock,
 * mot test kieu {@code verify(payments).save(...)} van xanh y het ke ca khi save() bi keo tro
 * lai chung transaction voi loi goi mang (luc do that ra no da rollback). Chi co DB that moi
 * phan biet duoc "da luu" voi "da COMMIT".
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de moi
 * nhip cua service tu mo va tu commit transaction cua no — dung nhu khi chay that. Doi lai,
 * du lieu O LAI trong DB dev sau khi chay, nen phai tu don o @AfterEach.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PaymentService.class, MoMoCheckoutService.class, InvoiceService.class,
        CuDanService.class, PaymentIpnLogWriter.class, MoMoCheckoutPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MoMoCheckoutPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
    }

    /** @DataJpaTest khong keo Jackson auto-config vao; PaymentService can mot ObjectMapper. */
    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @MockitoBean PaymentGateway momo;
    /** record() la @Transactional(MANDATORY) va se ghi that vao bang outbox — khong lien quan
     *  den thu dang do o day, mock cho khoi phai don dep them. */
    @MockitoBean OutboxRecorder outbox;

    @Autowired MoMoCheckoutService checkout;
    @Autowired PaymentService paymentService;
    @Autowired InvoiceService invoiceService;
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> hoaDonDaTao = new ArrayList<>();

    @AfterEach
    void don_du_lieu() {
        for (UUID id : hoaDonDaTao) {
            // Nhat ky IPN khong co invoice_id: don theo orderId cua chinh cac don da tao o day.
            jdbc.update("DELETE FROM billing.payment_ipn_log WHERE order_id IN "
                    + "(SELECT our_order_id FROM billing.payment WHERE invoice_id = ?)", id);
            jdbc.update("DELETE FROM billing.payment WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        hoaDonDaTao.clear();
    }

    private Invoice hoaDonUnpaid() {
        // apartment_code sinh rieng moi lan: test nay khong rollback, apartment_code co dinh se
        // dinh unique constraint invoice_mot_ky_mot_can ngay lan chay thu hai.
        String ma = "A-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-TX-" + System.nanoTime(), ma, "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        hoaDonDaTao.add(inv.getId());
        return inv;
    }

    /** Doc THANG bang JDBC, khong qua EntityManager cua test: chi du lieu da COMMIT moi thay. */
    private List<Map<String, Object>> paymentCuaHoaDon(UUID invoiceId) {
        return jdbc.queryForList(
                "SELECT status, our_order_id, pay_url, amount FROM billing.payment WHERE invoice_id = ? "
                        + "ORDER BY created_at", invoiceId);
    }

    private String trangThaiHoaDon(UUID invoiceId) {
        return jdbc.queryForObject("SELECT status FROM billing.invoice WHERE id = ?", String.class, invoiceId);
    }

    // ------------------------------------------------------- Huy hoa don (Critical vong 2)

    /**
     * Duong mat tien day du, chay tren DB that: cu dan dang mo tab MoMo voi mot payUrl con song
     * thi quan ly bam huy hoa don. payUrl do MoMo van nhan tra cho toi khi don het han. Neu viec huy khong
     * giet don dang treo, cu dan bam tra -> IPN ve -> hoa don CANCELLED bi lat thanh PAID.
     */
    @Test
    @DisplayName("C: huy hoa don giet don MoMo dang treo; tien ve sau do KHONG lat CANCELLED thanh PAID")
    void huy_hoa_don_giet_don_momo_dang_treo() {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/treo", "{}"));
        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/treo");

        invoiceService.update(inv.getId(), new UpdateInvoiceRequest(null, null, null, "CANCELLED"));

        var rows = paymentCuaHoaDon(inv.getId());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .as("payUrl da phat ra van song o MoMo: khong giet don la de nguyen cua thu tien")
                .containsEntry("status", "FAILED");
        assertThat(trangThaiHoaDon(inv.getId())).isEqualTo("CANCELLED");

        // Cu dan bam tra o tab cu truoc khi don kip chet o MoMo -> tien tru that -> IPN ve.
        String orderId = (String) rows.get(0).get("our_order_id");
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-TREO", 500_000, "{}"));
        paymentService.handleIpn(Map.of("orderId", orderId));

        assertThat(trangThaiHoaDon(inv.getId()))
                .as("hoa don da huy khong duoc quay lai bat ky trang thai nao khac, nhat la PAID")
                .isEqualTo("CANCELLED");
    }

    // ---------------------------------------------------------------- I1 (vong 2)

    /**
     * Thu tay MOT PHAN la luong duoc ho tro: RecordPaymentRequest chi rang buoc @Positive va
     * chotHoaDonNeuDuTien chi chot PAID khi cong don du. Don MoMo tao sau do ma van lay
     * totalAmount thi tong thu vuot qua so phai thu — thu thua tien cua cu dan.
     */
    @Test
    @DisplayName("I1: da thu tay 200k tren hoa don 500k -> don MoMo la 300k (phan con no), khong phai 500k")
    void don_momo_chi_bang_phan_con_no() {
        Invoice inv = hoaDonUnpaid();                                        // 500_000
        paymentService.recordManual(inv.getId(), new RecordPaymentRequest(200_000));
        assertThat(trangThaiHoaDon(inv.getId())).isEqualTo("UNPAID");        // thu chua du

        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/con-no", "{}"));

        checkout.startMoMo(inv.getId());

        org.mockito.Mockito.verify(momo).createPayment(anyString(), eq(300_000L), anyString());
        var donMoMo = paymentCuaHoaDon(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(donMoMo).hasSize(1);
        assertThat(donMoMo.get(0))
                .as("settle so khop r.amount() voi p.getAmount(); ghi sai so o day la ghi sai ca "
                        + "so tien se bi tru cua cu dan")
                .containsEntry("amount", 300_000L);
    }

    // ---------------------------------------------------------------- I2

    @Test
    @DisplayName("I2: MoMo loi khi tao don -> 502, nhung hang PENDING DA COMMIT va van con trong DB")
    void momo_loi_van_giu_hang_pending_da_commit() {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout doc response cua MoMo"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        var rows = paymentCuaHoaDon(inv.getId());
        assertThat(rows)
                .as("MoMo co the DA tao don du response timeout: mat hang nay la mat luon dau vet "
                        + "de khop IPN ve sau — tien tru cua khach ma he thong khong biet")
                .hasSize(1);
        assertThat(rows.get(0).get("status")).isEqualTo("PENDING");
        assertThat(rows.get(0).get("our_order_id")).isNotNull();
    }

    // ---------------------------------------------------------------- I4

    @Test
    @DisplayName("I4: MoMo loi khi tao don -> hoa don khong duoc ket lai o PROCESSING")
    void momo_loi_thi_hoa_don_khong_ket_o_PROCESSING() {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout doc response cua MoMo"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId())).isInstanceOf(ApiException.class);

        assertThat(trangThaiHoaDon(inv.getId()))
                .as("nhip 1 da COMMIT PROCESSING; khong ai go thi hoa don ket vinh vien — QuaHanJob "
                        + "chi quet UNPAID nen no cung khong bao gio thanh OVERDUE")
                .isEqualTo("UNPAID");
    }

    // ---------------------------------------------------------------- I1

    @Test
    @DisplayName("I1: don cu con PENDING (hang truoc V6, expires_at NULL) phai nhuong cho duoc cho don moi")
    void don_cu_khong_han_van_nhuong_cho_duoc() {
        Invoice inv = hoaDonUnpaid();
        String orderIdCu = "ORD-CU-" + System.nanoTime();
        // Hang co truoc V6: expires_at NULL -> conHan() false -> di thang vao nhanh "nhuong cho".
        jdbc.update("INSERT INTO billing.payment (id, invoice_id, amount, method, status, our_order_id, "
                        + "created_at) VALUES (?, ?, ?, 'MOMO', 'PENDING', ?, now())",
                UUID.randomUUID(), inv.getId(), 500_000L, orderIdCu);
        // 1000 = "cho nguoi dung", trang thai BINH THUONG cua don khach chua bam tra: settle giu
        // PENDING, nen don cu van con chan cho luc datChoDon chay.
        when(momo.queryStatus(orderIdCu))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}"));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/moi", "{}"));

        PayResponse res = checkout.startMoMo(inv.getId());

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/moi");
        var rows = paymentCuaHoaDon(inv.getId());
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0))
                .as("don cu phai duoc danh FAILED va UPDATE do phai xuong DB TRUOC khi INSERT don moi; "
                        + "neu de Hibernate tu xep thu tu thi insertions chay truoc updates -> dinh "
                        + "partial index payment_mot_don_cho_moi_hoa_don -> 409")
                .containsEntry("our_order_id", orderIdCu)
                .containsEntry("status", "FAILED");
        assertThat(rows.get(1)).containsEntry("status", "PENDING")
                .containsEntry("pay_url", "https://momo.vn/pay/moi");
    }

    // ---------------------------------------------------------------- I3

    @Test
    @DisplayName("I3: hai luong cung goi startMoMo -> khong ai nhan payUrl cua mot don khong con PENDING")
    void hai_luong_cung_startMoMo() throws Exception {
        Invoice inv = hoaDonUnpaid();
        when(momo.queryStatus(anyString()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}"));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult(
                        "https://momo.vn/pay/" + a.getArgument(0), "{}"));

        var batDau = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Object> goi = () -> {
            batDau.await();
            try {
                return checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                return e;
            }
        };
        Future<Object> f1 = pool.submit(goi);
        Future<Object> f2 = pool.submit(goi);
        batDau.countDown();
        List<Object> ketQua = List.of(f1.get(30, TimeUnit.SECONDS), f2.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        // Bat bien quan trong hon ket qua cua cuoc dua (thu tu hai luong khong the ep cho on dinh):
        // hoa don chi duoc co DUNG MOT don PENDING, va payUrl nao da phat ra thi phai tro toi
        // chinh don PENDING do. Mot payUrl tro toi don da FAILED la mot cua tra tien ma IPN ve
        // se khong chot duoc.
        var pending = paymentCuaHoaDon(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(pending).hasSize(1);
        for (Object kq : ketQua) {
            if (kq instanceof PayResponse res) {
                assertThat(res.payUrl())
                        .as("payUrl phat ra phai la cua don dang PENDING, khong phai cua don da chet")
                        .isEqualTo(pending.get(0).get("pay_url"));
            } else {
                assertThat(kq)
                        .as("nguoi thua phai nhan loi ro rang (409 hoac vi pham rang buoc -> 409 o "
                                + "ApiExceptionHandler), khong phai mot payUrl vo dung")
                        .isInstanceOfAny(ApiException.class, DataIntegrityViolationException.class);
            }
        }
    }

    @Test
    @DisplayName("I3: F5 dung luc nhip 2 dang goi MoMo -> khong ai cuop cho, khong ai nhan payUrl cua don da chet")
    void F5_giua_nhip_2() throws Exception {
        Invoice inv = hoaDonUnpaid();
        var dangGoiMoMo = new CountDownLatch(1);
        var choXongF5 = new CountDownLatch(1);
        // CHI luong thu nhat ket o nhip 2 (goi mang) cho toi khi luong F5 chay xong: tai hien
        // dung cua so ma don da COMMIT PENDING nhung CHUA co pay_url.
        var lanDau = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(momo.createPayment(anyString(), anyLong(), anyString())).thenAnswer(a -> {
            if (lanDau.getAndSet(false)) {
                dangGoiMoMo.countDown();
                assertThat(choXongF5.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}");
        });
        // MoMo chua kip biet orderId nay -> tra "khong tim thay don" (1005), khong phai DANG_XU_LY.
        when(momo.queryStatus(anyString()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1005, null, 500_000, "{}"));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Object> luong1 = pool.submit(() -> {
            try {
                return checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                return e;
            }
        });
        assertThat(dangGoiMoMo.await(30, TimeUnit.SECONDS)).isTrue();

        Object ketQuaF5;
        try {
            ketQuaF5 = checkout.startMoMo(inv.getId());
        } catch (RuntimeException e) {
            ketQuaF5 = e;
        }
        choXongF5.countDown();
        Object ketQua1 = luong1.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        var pending = paymentCuaHoaDon(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).get("pay_url")).isNotNull();
        for (Object kq : List.of(ketQua1, ketQuaF5)) {
            if (kq instanceof PayResponse res) {
                assertThat(res.payUrl())
                        .as("MoMo DA tao don that cho payUrl nay; phat no ra trong khi hang tuong ung "
                                + "khong con PENDING la mo mot cua tra tien ma IPN ve khong chot duoc")
                        .isEqualTo(pending.get(0).get("pay_url"));
            } else {
                assertThat(kq).isInstanceOfAny(ApiException.class, DataIntegrityViolationException.class);
            }
        }
        // Minor 1 (vong 3) — luong THUA nem 409 o nhip 3 va chay nhanh "go hoa don khoi PROCESSING".
        // Nhung PROCESSING tren hoa don nay la cua luong KIA, va don do co payUrl con song. Go no
        // di la de cu dan cam mot payUrl hop le tren mot hoa don hien UNPAID/OVERDUE: tra vao do
        // thi IPN roi vao nhanh "payment khong con PENDING" — tien ve ma khong chot duoc.
        assertThat(trangThaiHoaDon(inv.getId()))
                .as("con mot don MoMo con han thi hoa don phai o PROCESSING, bat ke luong nao vua that bai")
                .isEqualTo("PROCESSING");
    }

    /**
     * Truy van cua vong quet don hoa don ket PROCESSING. Phai chay tren DB that: no la mot subquery
     * {@code not exists} bac ngang giua hai entity KHONG co association nao noi voi nhau, va no
     * dua vao viec so sanh voi {@code expires_at} NULL (moi hang payment co truoc V6) cho ra
     * "khong con don song" chu khong phai "con song".
     */
    @Test
    @DisplayName("I2: chi hoa don PROCESSING khong con don MoMo con han moi bi quet, don con han thi khong")
    void quet_dung_hoa_don_ket_processing() {
        Invoice boDo = hoaDonUnpaid();
        Invoice dangTra = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}"));
        checkout.startMoMo(boDo.getId());
        checkout.startMoMo(dangTra.getId());
        assertThat(trangThaiHoaDon(boDo.getId())).isEqualTo("PROCESSING");
        assertThat(trangThaiHoaDon(dangTra.getId())).isEqualTo("PROCESSING");

        // Cu dan mo trang MoMo roi dong tab: khong IPN, khong quay lai. Don het han tai cho.
        jdbc.update("UPDATE billing.payment SET expires_at = now() - interval '1 minute' "
                + "WHERE invoice_id = ?", boDo.getId());

        assertThat(invoices.findProcessingKhongConDonMoMoSong(java.time.Instant.now()))
                .extracting(Invoice::getId)
                .contains(boDo.getId())
                .doesNotContain(dangTra.getId());

        paymentService.goHoaDonKhoiXuLy(boDo.getId());
        assertThat(trangThaiHoaDon(boDo.getId())).isEqualTo("UNPAID");
        assertThat(trangThaiHoaDon(dangTra.getId())).isEqualTo("PROCESSING");
    }

    @Test
    @DisplayName("duong thanh cong: payUrl duoc ghi, hoa don PROCESSING, dung mot don PENDING")
    void duong_thanh_cong() {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/ok", "{}"));

        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/ok");

        var rows = paymentCuaHoaDon(inv.getId());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("status", "PENDING")
                .containsEntry("pay_url", "https://momo.vn/pay/ok");
        assertThat(trangThaiHoaDon(inv.getId())).isEqualTo("PROCESSING");
        // F5 ngay sau do: tai dung don cu, khong goi MoMo lan hai (LOP 2 tren DB that).
        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/ok");
        org.mockito.Mockito.verify(momo, org.mockito.Mockito.times(1))
                .createPayment(anyString(), anyLong(), any());
    }

    // ------------------------------------------------- Critical 1 (vong cuoi)

    /**
     * Cua so rong dung bang MOT vong goi MoMo, va no la thu ma "mo 3 tab / F5 lien tuc" tao ra.
     *
     * <p>Luong A commit hang PENDING roi di goi {@code /create}. Luong B doc dung hang do — pay_url
     * con NULL nen {@code conHan()} false — roi vao {@code /query}. Trong luc B cho MoMo tra loi, A
     * ghi xong payUrl, COMMIT, va DA TRA payUrl_A cho trinh duyet. B quay lai voi ket luan lay tu
     * TRUOC vong /query do, danh FAILED hang cua A va mo don thu hai.
     *
     * <p>Ket cuc: HAI don MoMo cung song cho MOT hoa don, ca hai deu dang nam trong tay cu dan.
     * Tra ca hai la tru tien hai lan; IPN cua don A roi vao nhanh "payment khong con PENDING" va
     * chi de lai mot dong log.error.
     *
     * <p>{@code verify(momo, times(1)).createPayment(...)} la assert quan trong nhat o day: chinh
     * viec khong test nao khang dinh no la ly do loi nay lot qua ca vong review truoc.
     */
    @Test
    @DisplayName("C1: don A vua kip con han giua chung -> B KHONG duoc giet no de mo don thu hai")
    void khong_giet_don_vua_kip_con_han() throws Exception {
        Invoice inv = hoaDonUnpaid();
        var aDangGoiCreate = new CountDownLatch(1);
        var bDaVaoQuery = new CountDownLatch(1);
        var aDaTraPayUrl = new CountDownLatch(1);

        // Chi lan goi DAU cho: do la luong A, va no phai ket lai o nhip 2 du lau de B kip doc hang
        // PENDING chua co pay_url. Lan goi thu hai (neu co) la chinh cai loi dang duoc bat.
        var lanDau = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(momo.createPayment(anyString(), anyLong(), anyString())).thenAnswer(a -> {
            if (lanDau.getAndSet(false)) {
                aDangGoiCreate.countDown();
                assertThat(bDaVaoQuery.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}");
        });
        // B hoi trang thai don cu o nhip 0b. Ket lai o day cho toi khi A da COMMIT payUrl: day
        // chinh la vong goi mang lam ket luan cua B thanh cu. 1000 = "cho nguoi dung", don van song.
        when(momo.queryStatus(anyString())).thenAnswer(a -> {
            bDaVaoQuery.countDown();
            assertThat(aDaTraPayUrl.await(30, TimeUnit.SECONDS)).isTrue();
            return new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}");
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Object> fA = pool.submit(() -> {
                try { return checkout.startMoMo(inv.getId()); } catch (RuntimeException e) { return e; }
            });
            assertThat(aDangGoiCreate.await(30, TimeUnit.SECONDS)).isTrue();

            Future<Object> fB = pool.submit(() -> {
                try { return checkout.startMoMo(inv.getId()); } catch (RuntimeException e) { return e; }
            });
            assertThat(bDaVaoQuery.await(30, TimeUnit.SECONDS)).isTrue();

            Object ketQuaA = fA.get(30, TimeUnit.SECONDS);
            aDaTraPayUrl.countDown();
            Object ketQuaB = fB.get(30, TimeUnit.SECONDS);

            assertThat(ketQuaA)
                    .as("A di truoc va khong ai chen ngang no: A phai nhan duoc payUrl")
                    .isInstanceOf(PayResponse.class);
            String payUrlA = ((PayResponse) ketQuaA).payUrl();

            org.mockito.Mockito.verify(momo, org.mockito.Mockito.times(1))
                    .createPayment(anyString(), anyLong(), anyString());

            var pending = paymentCuaHoaDon(inv.getId()).stream()
                    .filter(r -> "PENDING".equals(r.get("status"))).toList();
            assertThat(pending).hasSize(1);
            assertThat(pending.get(0))
                    .as("payUrl da o trong tay cu dan roi: danh FAILED hang cua no la mo them mot "
                            + "cua tra tien ma IPN ve khong chot duoc")
                    .containsEntry("pay_url", payUrlA);

            if (ketQuaB instanceof PayResponse resB) {
                assertThat(resB.payUrl())
                        .as("B chi duoc nhan LAI dung don con song cua A, khong phai don thu hai")
                        .isEqualTo(payUrlA);
            } else {
                assertThat(ketQuaB).isInstanceOfAny(ApiException.class, DataIntegrityViolationException.class);
            }
            assertThat(trangThaiHoaDon(inv.getId())).isEqualTo("PROCESSING");
        } finally {
            aDaTraPayUrl.countDown();
            bDaVaoQuery.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    // ------------------------------------------------- I3 (vong cuoi): /query ngoai transaction

    /**
     * Duong xac nhan (/billing/return) nay cu dan cham toi duoc. Truoc day no doc hang payment CO
     * KHOA roi moi goi {@code /query} — ca hai trong CUNG mot {@code @Transactional}. Mot /query
     * cham giu khoa hang do suot thoi gian cho, chan MOI IPN cua chinh don do, va voi pool 10
     * connection thi vai request nhu vay la du lam dung ca billing-service.
     *
     * <p>Test do dung dieu do tren DB that: trong khi mot lan xac nhan dang ket o /query, mot IPN
     * cua CHINH don do phai chot duoc ngay. Neu khoa con bi giu, {@code ipn.get(...)} het gio.
     */
    @Test
    @DisplayName("I3: dang hoi MoMo /query thi IPN cua chinh don do van chot duoc (khong ai giu khoa)")
    void query_khong_giu_khoa_hang_payment() throws Exception {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/xn", "{}"));
        checkout.startMoMo(inv.getId());
        String orderId = (String) paymentCuaHoaDon(inv.getId()).get(0).get("our_order_id");

        var dangHoiMoMo = new CountDownLatch(1);
        var choXongIpn = new CountDownLatch(1);
        when(momo.queryStatus(orderId)).thenAnswer(a -> {
            dangHoiMoMo.countDown();
            assertThat(choXongIpn.await(30, TimeUnit.SECONDS)).isTrue();
            return new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}");
        });
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-XN", 500_000, "{}"));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> xacNhan = pool.submit(() -> checkout.xacNhan(orderId));
            assertThat(dangHoiMoMo.await(30, TimeUnit.SECONDS)).isTrue();

            Future<?> ipn = pool.submit(() -> {
                paymentService.handleIpn(Map.of("orderId", orderId, "amount", "500000"));
                return null;
            });
            try {
                ipn.get(10, TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                org.assertj.core.api.Assertions.fail(
                        "IPN bi chan: loi goi /query dang giu khoa hang payment trong transaction. "
                                + "Mot /query cham se chan moi IPN cua don do va lam can pool ket noi.");
            }
            choXongIpn.countDown();
            xacNhan.get(30, TimeUnit.SECONDS);

            assertThat(paymentCuaHoaDon(inv.getId()).get(0)).containsEntry("status", "SUCCEEDED");
            assertThat(trangThaiHoaDon(inv.getId())).isEqualTo("PAID");
        } finally {
            choXongIpn.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    // ------------------------------------------------- I7 (vong cuoi): payUrl null

    /**
     * MoMo bao loi NGHIEP VU trong body voi HTTP 200 (so tien duoi muc toi thieu la duong co that:
     * datChoDon tao don theo PHAN CON NO, nen mot phan du nho sau khi da thu tay mot phan roi
     * xuong duoi muc do). Truoc day cai do di tiep thanh payUrl null, duoc LUU vao payment va tra
     * ve voi HTTP 200 — roi lop idempotency cache lai chinh cai null do.
     */
    @Test
    @DisplayName("I7: MoMo tra ve khong co payUrl -> 502, KHONG luu payUrl null, KHONG tra 200")
    void payUrl_null_khong_bao_gio_thanh_cong() {
        Invoice inv = hoaDonUnpaid();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult(null, "{\"resultCode\":11,\"message\":\"so tien khong hop le\"}"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThat(paymentCuaHoaDon(inv.getId()).get(0))
                .as("payUrl null khong duoc luu: no se duoc tra ve nhu thanh cong o lan F5 sau")
                .containsEntry("pay_url", null);
        assertThat(trangThaiHoaDon(inv.getId()))
                .as("nhip 1 da COMMIT PROCESSING; khong go thi hoa don ket vinh vien")
                .isEqualTo("UNPAID");
    }

    // ------------------------------- Khoa hang hoa don o update() va datChoDon() (vong nay)

    /**
     * Giu luong "chot tien" lai NGAY SAU khi no da khoa hang hoa don va dat PAID + ghi
     * payment.received, nhung TRUOC khi commit. Doi lai:
     *
     * <ul>
     *   <li>{@code chotHoaDonNeuDuTien} goi {@code outbox.record(...)} ngay sau
     *       {@code inv.setStatus("PAID")}, tuc la ben trong transaction va sau khi khoa hang hoa
     *       don da nam trong tay — dung diem hen can thiet;</li>
     *   <li>ngu MOT KHOANG CO DINH chu khong doi latch: khoang do phai du dai de luong kia chay
     *       TRON VEN neu khong co gi chan no. Neu duong kia doc hoa don CO KHOA thi no ket lai o
     *       chinh phep doc va latch/sleep nay thanh mot may do khoa.</li>
     * </ul>
     */
    private CountDownLatch chanLaiOTruocLucCommitTien() {
        var dangGhiSuKien = new CountDownLatch(1);
        doAnswer(a -> {
            dangGhiSuKien.countDown();
            Thread.sleep(400);
            return null;
        }).when(outbox).record(any());
        return dangGhiSuKien;
    }

    /**
     * Khe cuoi cung cua ho "doc hoa don khong khoa roi ghi": {@code InvoiceService.update}.
     *
     * <p>Vong truoc da bat no khoa hang PAYMENT truoc (thu tu co dinh §5b), nhung hang HOA DON
     * van doc bang {@code findById} khong khoa. Khi hoa don KHONG co don MoMo dang cho, phep doc
     * co khoa kia khong tra ve gi ca — tuc la lenh huy khong giu bat ky khoa nao — va toan bo
     * quyet dinh "hoa don con UNPAID nen huy duoc" dua tren mot anh chup co the da cu.
     *
     * <p>Kich ban o day la duong ngan nhat toi ket cuc do: ke toan thu tien mat (mot duong CHOT
     * PAID that su, di qua {@code chotHoaDonNeuDuTien} va phat {@code payment.received}) trong khi
     * quan tri bam huy. Khong khoa: lenh huy doc thay UNPAID, quyet dinh huy, roi {@code UPDATE}
     * cua no xep hang sau luong thu tien va DAP CANCELLED len mot hoa don vua thanh PAID.
     * Ket cuc: tien da nhan, su kien da phat, hoa don hien "da huy" — tien mat dau.
     *
     * <p>Chu y vi sao khong dung IPN lam luong chot tien o day: IPN doc hang payment CO KHOA
     * ({@code findByOurOrderIdForUpdate}), va lenh huy cung doi dung hang do qua
     * {@code findPendingMoMoForUpdate}, nen hai duong da bi khoa payment xep hang san — test do
     * XANH ca khi chua sua. Cua so that su nam o dung cho hoa don KHONG co don MoMo dang cho.
     */
    @Test
    @DisplayName("huy hoa don dung luc tien dang duoc chot -> KHONG duoc dap CANCELLED len hoa don da PAID")
    void huy_khong_duoc_dap_len_hoa_don_vua_PAID() throws Exception {
        Invoice inv = hoaDonUnpaid();                                    // 500_000, khong co don MoMo
        CountDownLatch dangChotTien = chanLaiOTruocLucCommitTien();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> luongThuTien = pool.submit(() -> {
                try {
                    paymentService.recordManual(inv.getId(), new RecordPaymentRequest(500_000));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            });
            assertThat(dangChotTien.await(30, TimeUnit.SECONDS)).isTrue();

            Object ketQuaHuy;
            try {
                ketQuaHuy = invoiceService.update(inv.getId(),
                        new UpdateInvoiceRequest(null, null, null, "CANCELLED"));
            } catch (RuntimeException e) {
                ketQuaHuy = e;
            }
            assertThat(luongThuTien.get(30, TimeUnit.SECONDS)).isNull();

            // Tien DA nhan va su kien DA phat — do la nua dau cua ket cuc xau.
            assertThat(paymentCuaHoaDon(inv.getId()))
                    .hasSize(1)
                    .allSatisfy(r -> assertThat(r).containsEntry("status", "SUCCEEDED"));
            org.mockito.Mockito.verify(outbox).record(any());

            // Nua sau khong duoc phep xay ra.
            assertThat(trangThaiHoaDon(inv.getId()))
                    .as("tien da nhan + payment.received da phat: hoa don KHONG duoc hien CANCELLED")
                    .isEqualTo("PAID");
            assertThat(ketQuaHuy)
                    .as("hoa don da PAID thi lenh huy phai bi tu choi, khong duoc am tham thanh cong")
                    .isInstanceOf(ApiException.class);
            assertThat(((ApiException) ketQuaHuy).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    /**
     * Cung mot khe, tren duong con lai: {@code PaymentService.datChoDon}.
     *
     * <p>Guard {@code khongConThuDuoc(inv)} la thu duy nhat chan viec mo them mot cua thu tien tren
     * hoa don da PAID/CANCELLED, va no doc hoa don bang {@code findById} khong khoa. Trong khi ke
     * toan dang chot 500_000 tien mat (chua commit), luong startMoMo doc ban cu thay UNPAID, cong
     * {@code daThuDuoc} ra 0 -> con no 500_000, mo mot don MoMo PENDING 500_000 va DAP PROCESSING
     * len hoa don vua thanh PAID.
     *
     * <p>Ket cuc: hoa don da thu du tien nhung mang mot payUrl con song trong tay cu dan — bam vao
     * la tru tien lan hai, va IPN ve se roi vao nhanh "payment khong con PENDING"/"hoa don da PAID"
     * chi de lai mot dong log.
     */
    @Test
    @DisplayName("dat cho don MoMo dung luc tien dang duoc chot -> KHONG duoc mo don tren hoa don da PAID")
    void dat_cho_don_khong_duoc_mo_cua_thu_tien_tren_hoa_don_vua_PAID() throws Exception {
        Invoice inv = hoaDonUnpaid();                                    // 500_000, khong co don MoMo
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}"));
        CountDownLatch dangChotTien = chanLaiOTruocLucCommitTien();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> luongThuTien = pool.submit(() -> {
                try {
                    paymentService.recordManual(inv.getId(), new RecordPaymentRequest(500_000));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            });
            assertThat(dangChotTien.await(30, TimeUnit.SECONDS)).isTrue();

            Object ketQuaMoDon;
            try {
                ketQuaMoDon = checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                ketQuaMoDon = e;
            }
            assertThat(luongThuTien.get(30, TimeUnit.SECONDS)).isNull();

            assertThat(trangThaiHoaDon(inv.getId()))
                    .as("hoa don da thu du tien khong duoc quay lai PROCESSING")
                    .isEqualTo("PAID");
            assertThat(paymentCuaHoaDon(inv.getId()))
                    .as("mot don MoMo PENDING tren hoa don da PAID la mot cua tru tien lan hai")
                    .hasSize(1)
                    .allSatisfy(r -> assertThat(r).containsEntry("status", "SUCCEEDED"));
            assertThat(ketQuaMoDon)
                    .as("hoa don da PAID thi khong con gi de tra: phai tu choi ro rang")
                    .isInstanceOf(ApiException.class);
            assertThat(((ApiException) ketQuaMoDon).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
