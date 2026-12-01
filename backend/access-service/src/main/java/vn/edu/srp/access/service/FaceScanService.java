package vn.edu.srp.access.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import jakarta.annotation.PreDestroy;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.event.FaceDecided;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.event.LuotDuocVao;

/**
 * Quet mat tai cong: nhan dang, ra quyet dinh, ghi nhat ky.
 *
 * <p>Day la NOI DUY NHAT ra quyet dinh cho vao hay chan. ai-service chi tra
 * similarity va liveness tho; moi nguong nam o day va deu cau hinh duoc.
 *
 * <p>Kiosk KHONG duoc tu quyet: no gui khung hinh len va nhan ket qua ve. Khi roi
 * vao vung giua, diem duoc luu PHIA MAY CHU va bao ve chi gui lai mot pendingId —
 * kiosk khong the tu bao "toi duoc 0.99 diem".
 *
 * <p>TRANG THAI TRONG BO NHO: ca ba bang {@code dangCho}, {@code chiMucDangCho} va
 * {@code luotGanNhat} deu chi song trong mot tien trinh. Khoi dong lai access-service la
 * mat sach — nguoi dang dung truoc camera luc do se bi tinh la mot luot di qua moi va
 * sinh them mot dong nhat ky, con the cho bao ve chot dang mo thi 404. Danh doi co y:
 * xem javadoc cua {@link #luotGanNhat}.
 */
@Service
public class FaceScanService {

    private static final Logger log = LoggerFactory.getLogger(FaceScanService.class);

    /** Ly do tra ve khi khung hinh nay den sau luc bao ve da chot xong. */
    private static final String LY_DO_DA_CHOT = "bao ve vua chot luot quet nay";

    /** Mot khuon mat ai-service nhan duoc trong khung hinh. */
    public record MatNhanDuoc(int[] bbox, String residentId, double similarity, double liveness) { }

    /** Trang thai cho bao ve chot, giu trong bo nho. hoSo co the null neu tra that bai. */
    private record ChoXacNhan(String residentId, String gate, String direction,
                              double similarity, double liveness, Instant taoLuc,
                              AccessDto.ResidentLookup hoSo, UUID cameraId, String lyDo) { }

    /** Mot luot cho con han do camera RTSP sinh ra. lyDo: vi sao phai hoi bao ve (vd nguy co anh gia). */
    public record LuotChoCamera(UUID pendingId, UUID cameraId, String gate, String direction,
                                String subjectName, String apartmentCode, String residentStatus,
                                double similarity, double liveness, Instant taoLuc, String lyDo) {
        /** Ten camera nam o GateCamera, nguoi goi tu tra roi gan vao. */
        public AccessDto.FacePendingResponse voiTenCamera(String cameraName) {
            return new AccessDto.FacePendingResponse(pendingId.toString(), cameraId, cameraName,
                    gate, direction, subjectName, apartmentCode, residentStatus,
                    similarity, liveness, taoLuc, lyDo);
        }
    }

    /** Mot ho so cu dan da tra duoc, kem thoi diem tra de biet khi nao phai hoi lai. */
    private record HoSoDaTra(AccessDto.ResidentLookup hoSo, Instant layLuc) { }

    /**
     * Mot luot di qua dang mo cua (identifier|gate|direction).
     *
     * @param lanThayCuoi khoanh khac GAN NHAT thay nguoi nay truoc camera — moi khung hinh
     *                    deu day moc nay len, ke ca khung khong ghi dong nao.
     * @param ketQuaDaGhi quyet dinh DA vao so trong luot nay, null neu luot nay chua ghi
     *                    dong nao (vd moi chi dung the cho bao ve chot).
     * @param ghiLuc      khoanh khac ghi dong {@code ketQuaDaGhi}, null neu chua ghi — moc
     *                    tinh thoi gian nghi sau mot lan cho vao.
     */
    private record LuotDangMo(Instant lanThayCuoi, String ketQuaDaGhi, Instant ghiLuc) { }

    /**
     * Ket qua cua mot lan hoi "khung nay co dang mot dong nhat ky khong", kem duong lui.
     *
     * @param duocGhi     co ghi dong nay khong
     * @param trangThaiCu {@link LuotDangMo} cua khoa NGAY TRUOC lan danh dau nay, null neu
     *                    khoa chua tung ton tai. Chi dung khi luot ghi that bai — xem
     *                    {@link #khoiPhucDanhDau}.
     */
    private record QuyetDinhGhi(boolean duocGhi, LuotDangMo trangThaiCu) { }

    private final AccessEventRepository events;
    private final RestClient aiClient = RestClient.create();
    private final RestClient doorClient;
    private final RestClient residenceClient;
    /** Thiết bị chậm/mất mạng không được chặn request nhận diện khuôn mặt. */
    private final ExecutorService esp32Executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "esp32-face-command");
        t.setDaemon(true);
        return t;
    });
    private final Map<UUID, ChoXacNhan> dangCho = new ConcurrentHashMap<>();
    /**
     * Chi muc phu (residentId|gate|direction) -> pendingId dang mo, de gop cac khung
     * hinh lien tiep cua CUNG mot nguoi vao CUNG mot luot cho.
     *
     * <p>Co gate va direction trong khoa vi mot cong khac hay mot chieu khac la mot su
     * kien ra vao KHAC — gop chung lai la nuot mat mot luot ra/vao that.
     */
    private final Map<String, UUID> chiMucDangCho = new ConcurrentHashMap<>();
    /** Bo dem residentId -> ho so da tra, de khoi hoi residence-service moi khung hinh. */
    private final Map<String, HoSoDaTra> demHoSo = new ConcurrentHashMap<>();
    /**
     * (identifier|gate|direction) -> luot di qua dang mo. Day la TOAN BO co che chong ghi
     * lap cua luong quet mat — xem {@link #ghiNeuChuaTrung}.
     *
     * <p>SONG TRONG BO NHO, va do la mot danh doi co y. Khoi dong lai access-service la
     * mat het moc "lan thay": nguoi dang dung truoc camera luc do se duoc tinh la mot luot
     * moi va sinh THEM MOT DONG nhat ky. Mot dong thua sau moi lan khoi dong lai la gia
     * re hon nhieu so voi mot bang trang thai trong Postgres (hoac Redis) chi de dem khung
     * hinh — thu nay doi moi 500ms cho moi nguoi dang dung truoc moi camera.
     */
    private final Map<String, LuotDangMo> luotGanNhat = new ConcurrentHashMap<>();

    @Value("${services.ai-uri:http://localhost:8000}")
    private String aiUri;
    @Value("${services.residence-uri:http://localhost:8082}")
    private String residenceUri;
    /** Dia chi ESP32 dieu khien relay, de trong thi khong gui lenh mo cua. */
    @Value("${door.esp32-url:}")
    private String esp32DoorUrl;
    @Value("${face.threshold.auto-allow:0.55}")
    private double nguongChoPhep;
    @Value("${face.threshold.ask-guard:0.40}")
    private double nguongHoiBaoVe;
    @Value("${face.threshold.liveness:0.60}")
    private double nguongLiveness;
    @Value("${face.dedupe-window-seconds:12}")
    private long cuaSoChongLapGiay;
    @Value("${face.unknown-dedupe-window-seconds:5}")
    private long cuaSoNguoiLaGiay;
    /** Da cho vao (va mo cua) thi cung nguoi/cong/chieu khong ghi, khong mo lai trong chung nay giay. */
    @Value("${face.allow-cooldown-seconds:60}")
    private long nghiSauChoPhepGiay;
    /** Cong vua co anh gia thi trong chung nay giay khong tu cho qua, dua bao ve chot (FaceDecision). */
    @Value("${face.spoof-guard-seconds:30}")
    private long canhGiacAnhGiaGiay;
    /** gate -> lan cuoi phat hien anh gia (liveness duoi nguong). Song trong bo nho nhu luotGanNhat. */
    private final Map<String, Instant> anhGiaGanNhat = new ConcurrentHashMap<>();
    /** Can chung nay khung liveness thap trong cua so moi ket luan anh gia (FaceDecision.CHUA_CHAC). */
    @Value("${face.spoof-confirm-frames:3}")
    private int soKhungXacNhanAnhGia;
    @Value("${face.spoof-confirm-window-seconds:2}")
    private long cuaSoXacNhanAnhGiaGiay;
    /** gate -> moc thoi gian cac khung liveness thap gan day. Song trong bo nho nhu anhGiaGanNhat. */
    private final Map<String, Deque<Instant>> khungThapGanDay = new ConcurrentHashMap<>();
    @Value("${face.pending-ttl-seconds:120}")
    private long ttlChoXacNhanGiay;
    @Value("${residence.lookup-cache-ttl-seconds:60}")
    private long ttlDemHoSoGiay;

    private final AlertService alerts;
    private final ApplicationEventPublisher publisher;

    public FaceScanService(AccessEventRepository events,
                    @Value("${residence.lookup-timeout-ms:2000}") int residenceTimeoutMs,
                    AlertService alerts, ApplicationEventPublisher publisher) {
        this.events = events;
        this.alerts = alerts;
        this.publisher = publisher;
        // KHONG dung RestClient.create() tran (khong timeout): residence-service treo
        // la giu vo thoi han mot luot quet co nguoi dang dung cho truoc cong. 2s vi day
        // chi la mot truy van theo khoa chinh — lau hon the thi thieu ten con hon treo.
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(residenceTimeoutMs);
        rf.setReadTimeout(residenceTimeoutMs);
        this.residenceClient = RestClient.builder().requestFactory(rf).build();

        // ESP32 mat ket noi khong duoc lam treo luong quet mat qua lau. 3s chu khong 1s:
        // ESP32 dang ngu WiFi (modem sleep) qua hotspot do duoc ~1.1s moi bat tay xong
        // lan dau. Lenh chay tren esp32Executor nen cho lau khong chan luot quet.
        SimpleClientHttpRequestFactory doorRf = new SimpleClientHttpRequestFactory();
        doorRf.setConnectTimeout(3000);
        doorRf.setReadTimeout(3000);
        this.doorClient = RestClient.builder().requestFactory(doorRf).build();
    }

    // --- nhan dang --------------------------------------------------------

    public List<AccessDto.FaceResult> nhanDang(byte[] anh, String tenFile,
                                               String gate, String direction) {
        return xuLy(goiAiNhanDang(anh, tenFile), gate, direction);
    }

    public List<AccessDto.FaceResult> xuLy(List<MatNhanDuoc> mats, String gate, String direction) {
        return xuLy(mats, gate, direction, null);
    }

    /** Loi quyet dinh dung chung cho kiosk va camera RTSP. */
    public List<AccessDto.FaceResult> xuLy(List<MatNhanDuoc> mats, String gate, String direction,
                                           UUID cameraId) {
        FaceDecision.Nguong nguong =
                new FaceDecision.Nguong(nguongChoPhep, nguongHoiBaoVe, nguongLiveness);

        List<AccessDto.FaceResult> ra = new ArrayList<>();
        for (MatNhanDuoc m : mats) {
            boolean anhGiaDaXacNhan = false;
            if (FaceDecision.laAnhGia(m.liveness(), nguong)) {
                anhGiaDaXacNhan = demKhungThap(gate);
                if (anhGiaDaXacNhan) {
                    anhGiaGanNhat.put(gate, Instant.now());
                }
            }
            Instant anhGiaLuc = anhGiaGanNhat.get(gate);
            boolean vuaCoAnhGia = anhGiaLuc != null
                    && anhGiaLuc.isAfter(Instant.now().minusSeconds(canhGiacAnhGiaGiay));
            FaceDecision.KetLuan kl = FaceDecision.quyetDinh(m.residentId(), m.similarity(),
                    m.liveness(), nguong, vuaCoAnhGia, anhGiaDaXacNhan);

            String pendingId = null;
            String decision;
            String lyDo = kl.lyDo();
            boolean daGhi = false;
            // Tra ten cho MOI quyet dinh, khong rieng nhanh hoi bao ve. Nguoi duoc nhan ra
            // sach di thang vao ALLOWED va khong bao gio sinh luot cho, nen khi chi nhanh
            // hoi bao ve tra ten thi nhat ky cua bao ve chi con mot cot UUID cat ngan lap
            // lai, con access_event cua dung nhung luot do deu ghi "KHONG XAC DINH".
            // Gia phai tra (2 luot goi mang moi giay) da duoc bo dem lo di — xem hoSoCuaCuDan.
            AccessDto.ResidentLookup hoSo = hoSoCuaCuDan(m.residentId());
            if (kl.ketQua() == FaceDecision.KetQua.CHUA_CHAC) {
                // Khung thap le: khong mo cua, khong ghi so, khong canh bao — cho khung sau.
                decision = "DENIED";
            } else if (kl.ketQua() == FaceDecision.KetQua.HOI_BAO_VE) {
                // Khung nay khong ghi dong nao, nhung VAN la mot lan THAY nguoi do truoc
                // camera: phai day moc len, neu khong thi dung yen cho bao ve chot cung
                // lam luot di qua "het han" va khung sau lai mo mot luot moi.
                chamLanThay(m.residentId(), gate, direction);
                // BUOC 1: luot di qua nay DA DUOC DINH DOAT roi thi DUNG HOI LAI. Kiosk
                // ban ~2 khung/giay, nen ngay sau khi bao ve bam "Cho vao" van con nhung
                // khung tiep theo cua dung nguoi do bay len. Khong co buoc nay thi duyet
                // xong the lai hien lai, khong bao gio dut.
                //
                // "Dinh doat" = da ALLOWED, hoac bao ve dich than quyet (operator_id co
                // gia tri). DENIED TU DONG khong tinh — xem javadoc ketQuaDaDinhDoat:
                // chan theo no la chan cung nguoi that trong cua so chong lap vi mot khung hinh nhoe.
                Optional<String> daDinhDoat = events.ketQuaDaDinhDoat(m.residentId(), gate,
                        direction, Instant.now().minusSeconds(
                                Math.max(cuaSoChongLapGiay, nghiSauChoPhepGiay)));
                if (daDinhDoat.isPresent()) {
                    // Tra lai dung quyet dinh do, khong pendingId, KHONG ghi them dong nao.
                    decision = daDinhDoat.get();
                    lyDo = LY_DO_DA_CHOT;
                } else {
                    // CHUA ghi access_event: chua ai chot thi chua co su kien ra vao nao.
                    // BUOC 2 + 3: dung lai luot cho con hieu luc cua cung nguoi/cong/chieu,
                    // khong co thi moi mo luot moi.
                    UUID khoa = moHoacDungLaiLuotCho(m.residentId(), gate, direction,
                            m.similarity(), m.liveness(), hoSo, cameraId, lyDo);
                    // Muc cho la nguon su that: dung lai thi tra ho so DA LUU cua no.
                    ChoXacNhan luot = dangCho.get(khoa);
                    if (luot != null) {
                        hoSo = luot.hoSo();
                    }
                    pendingId = khoa.toString();
                    donChoXacNhanHetHan();
                    decision = "PENDING";
                }
            } else {
                decision = kl.ketQua() == FaceDecision.KetQua.CHO_PHEP ? "ALLOWED" : "DENIED";
                daGhi = ghiNeuChuaTrung(m.residentId(), gate, direction, decision, lyDo,
                        (float) m.similarity(), null, hoSo);
                if (daGhi && "ALLOWED".equals(decision)) {
                    moCuaEsp32(gate, direction);
                }
                if ("ALLOWED".equals(decision)) {
                    dongLuotChoDaChoQua(m.residentId(), gate, direction);
                }
            }

            ra.add(new AccessDto.FaceResult(m.bbox(), m.residentId(),
                    lamTron(m.similarity()), lamTron(m.liveness()),
                    decision, lyDo, pendingId,
                    hoSo == null ? null : hoSo.fullName(),
                    hoSo == null ? null : hoSo.apartmentCode(),
                    hoSo == null ? null : hoSo.status(), daGhi));
        }
        return ra;
    }

    /**
     * Ghi nhan mot khung liveness thap o cong nay; tra true khi trong cua so da co du
     * khung thap de ket luan anh gia. Dem theo cong chu khong theo nguoi: anh in cua cu dan
     * nao cung la anh gia, va khung thap thuong di kem nhan dang sai nguoi.
     */
    private boolean demKhungThap(String gate) {
        Instant bay = Instant.now();
        Instant moc = bay.minusMillis(cuaSoXacNhanAnhGiaGiay * 1000);
        Deque<Instant> khung = khungThapGanDay.computeIfAbsent(gate, g -> new ArrayDeque<>());
        synchronized (khung) {
            while (!khung.isEmpty() && !khung.peekFirst().isAfter(moc)) {
                khung.removeFirst();
            }
            khung.addLast(bay);
            return khung.size() >= Math.max(1, soKhungXacNhanAnhGia);
        }
    }

    // --- bao ve chot ------------------------------------------------------

    public AccessDto.FaceResult xacNhan(UUID pendingId, boolean choPhep, UUID operatorId) {
        ChoXacNhan cho = dangCho.remove(pendingId);   // dung MOT lan
        if (cho == null || hetHan(cho)) {
            throw new AccessApiException(HttpStatus.NOT_FOUND,
                    "Luot quet nay khong con hieu luc, moi quet lai");
        }

        String decision = choPhep ? "ALLOWED" : "DENIED";
        String lyDo = choPhep ? null : "bao ve tu choi sau khi doi chieu";
        // Diem lay tu trang thai DA LUU phia may chu, khong phai tu kiosk gui len.
        boolean moiGhi = ghiNeuChuaTrung(cho.residentId(), cho.gate(), cho.direction(), decision, lyDo,
                (float) cho.similarity(), operatorId, cho.hoSo());
        if (moiGhi && choPhep) {
            moCuaEsp32(cho.gate(), cho.direction());
        }
        publisher.publishEvent(new FaceDecided(pendingId.toString(), decision));

        AccessDto.ResidentLookup hoSo = cho.hoSo();
        return new AccessDto.FaceResult(null, cho.residentId(),
                lamTron(cho.similarity()), lamTron(cho.liveness()), decision, lyDo, null,
                hoSo == null ? null : hoSo.fullName(),
                hoSo == null ? null : hoSo.apartmentCode(),
                hoSo == null ? null : hoSo.status(), moiGhi);
    }

    /** Cac luot cho con han do camera RTSP sinh ra, de man hinh bao ve hien thi. */
    public List<LuotChoCamera> dangChoTuCamera() {
        List<LuotChoCamera> ra = new ArrayList<>();
        dangCho.forEach((id, c) -> {
            if (c.cameraId() != null && !hetHan(c)) {
                AccessDto.ResidentLookup hs = c.hoSo();
                ra.add(new LuotChoCamera(id, c.cameraId(), c.gate(), c.direction(),
                        hs == null ? null : hs.fullName(),
                        hs == null ? null : hs.apartmentCode(),
                        hs == null ? null : hs.status(),
                        lamTron(c.similarity()), lamTron(c.liveness()), c.taoLuc(), c.lyDo()));
            }
        });
        ra.sort(Comparator.comparing(LuotChoCamera::taoLuc));
        return ra;
    }

    // --- phu tro ----------------------------------------------------------

    /**
     * Ghi mot dong nhat ky, tru khi khung hinh nay chi la them mot khoanh khac cua MOT
     * luot di qua da vao so roi.
     *
     * <p>BAT BUOC di qua AccessEvent.faceScan(...): constructor tran cua AccessEvent
     * khong dat gate lan match_score, dung no la ghi thieu dung hai cot cua V6.
     *
     * <p>DANH DAU CHI DUNG KHI DA GHI XONG. Danh dau truoc roi saveAndFlush nem loi la mo
     * mot lo hong nhat ky IM LANG: luot do coi nhu "da ghi", moi khung sau trong cung luot
     * lang le bo qua, va nguoi do di qua cong ma KHONG co dong nao trong so. Khong can DB
     * chet moi dinh — mot vi pham CHECK (vd access_tu_choi_phai_co_ly_do, hay bat ky rang
     * buoc nao them sau nay) nem y het, trong khi DB van khoe. Vi vay quyet dinh va dau
     * ghi van dat trong compute() de giu tinh nguyen tu, nhung neu ghi hong thi KHOI PHUC
     * dung trang thai truoc do roi nem tiep — khung sau se thu ghi lai.
     */
    private boolean ghiNeuChuaTrung(String residentId, String gate, String direction,
                                    String decision, String lyDo, Float diem, UUID operatorId,
                                    AccessDto.ResidentLookup hoSo) {
        String ma = residentId == null ? AccessEvent.IDENTIFIER_UNKNOWN : residentId;
        QuyetDinhGhi quyet = duocGhi(ma, gate, direction, decision, operatorId);
        if (!quyet.duocGhi()) {
            return false;
        }
        AccessEvent saved;
        try {
            // hoSo den tu bo dem nen dong ALLOWED/DENIED tu dong cung co ten that. Van co
            // the null (khong nhan ra ai, hoac residence-service dang chet) — luc do
            // AccessEvent.faceScan tu dat SUBJECT_NAME_UNKNOWN.
            saved = events.saveAndFlush(AccessEvent.faceScan(ma,
                    hoSo == null ? null : hoSo.fullName(),
                    hoSo == null ? null : hoSo.apartmentCode(),
                    direction, decision, lyDo, diem, gate, operatorId));
        } catch (RuntimeException e) {
            khoiPhucDanhDau(ma, gate, direction, quyet.trangThaiCu());
            throw e;   // FAIL-CLOSED: kiosk phai thay loi, khong duoc nuot
        }
        // Sau khoi try: canh bao hong KHONG duoc coi la ghi nhat ky hong (tuEventAnToan khong nem).
        alerts.tuEventAnToan(saved);
        if (AccessEvent.DECISION_ALLOWED.equals(decision)) {
            publisher.publishEvent(new LuotDuocVao(gate, direction));
        }
        return true;
    }

    /** Gui lenh mo relay ESP32 sau khi ALLOWED da duoc ghi nhat ky thanh cong. */
    private void moCuaEsp32(String gate, String direction) {
        String baseUrl = esp32DoorUrl == null ? "" : esp32DoorUrl.trim().replaceAll("/+$", "");
        if (baseUrl.isBlank()) {
            log.debug("Bo qua lenh mo cua ESP32: chua cau hinh door.esp32-url");
            return;
        }
        esp32Executor.execute(() -> {
            try {
                String phanHoi = doorClient.get()
                        .uri(baseUrl + "/open")
                        .retrieve()
                        .body(String.class);
                log.info("Da gui lenh mo cua toi ESP32 tai cong {} ({}) — {}", gate, direction, phanHoi);
            } catch (RestClientException e) {
                // Nhan dang va access_event van giu nguyen; chi thiet bi cua khong phan hoi.
                log.warn("Khong the gui lenh mo cua toi ESP32 tai cong {}: {}", gate, e.getMessage());
            }
        });
    }

    @PreDestroy
    void dungEsp32Executor() {
        esp32Executor.shutdownNow();
    }

    /**
     * Khoi phuc dau ghi ve dung trang thai TRUOC lan thu ghi vua hong.
     *
     * <p>Dat lai nguyen {@link LuotDangMo} cu (ca {@code lanThayCuoi} lan
     * {@code ketQuaDaGhi}), KHONG phai xoa khoa. Xoa khoa la bien mot luot dang mo thanh
     * luot moi: khung ngay sau do se ghi lai ca nhung dong ma luot nay DA ghi thanh cong
     * tu truoc — sua mot lo hong bang cach mo mot lo trung lap.
     *
     * <p>Khoa chua tung ton tai (luot moi tinh) thi khoi phuc dung nghia la bo han khoa
     * di: truoc do khong he co luot nao.
     *
     * <p>Thua trong cuoc dua voi mot khung khac cung nguoi: xau nhat la dap len moc
     * {@code lanThayCuoi} mo hon mot chut, tuc co the ghi THEM mot dong. Chieu sai do la
     * chieu chap nhan duoc — chieu con lai la im lang mat dong.
     */
    private void khoiPhucDanhDau(String ma, String gate, String direction, LuotDangMo cu) {
        String khoa = khoaGop(ma, gate, direction);
        if (cu == null) {
            luotGanNhat.remove(khoa);
        } else {
            luotGanNhat.put(khoa, cu);
        }
    }

    /**
     * Khung hinh nay co dang mot DONG NHAT KY khong? Va ghi nhan no vao luot dang mo.
     *
     * <p>Kiosk ban ~2 khung/giay: mot nguoi dung 10 giay la ~20 khung cua CUNG mot lan di
     * qua cong. Nhat ky phai ghi LUOT DI QUA, khong phai khung hinh.
     *
     * <p>CUA SO TRUOT THEO LAN THAY CUOI, khong theo dong ghi cuoi. Ban truoc do bang mot
     * truy van "da co dong giong het trong cua so chong lap qua chua", nen dung lau ra hai
     * dong va dung 5 phut ra muoi dong — dung ta cai nhan o giao dien ("dung lau cung chi
     * mot dong"). O day moi khung deu day {@code lanThayCuoi} len, ke ca khung khong ghi
     * gi, nen dung bao lau cung chi la MOT luot; phai roi khoi camera lau hon cua so thi
     * lan quay lai moi la luot moi.
     *
     * <p>BAT DOI XUNG THEO QUYET DINH, va co y khong doi xung:
     * <ul>
     *   <li>Luot nay da ghi ALLOWED -> DENIED TU DONG sau do KHONG ghi. Nguoi da duoc cho
     *       vao ma may cham mot khung nhoe 0.36 thi do la NHIEU, khong phai mot lan bi
     *       chan; ghi no vao la dung mot dong "bi tu choi" gia vao ho so an ninh cua cu
     *       dan. Ban truoc co decision trong khoa chong trung nen ghi tuot.</li>
     *   <li>Luot nay da ghi DENIED -> ALLOWED sau do VAN ghi. Thu hong roi vao duoc la
     *       mot su kien that, va chinh cu dan can thay minh da vao duoc.</li>
     *   <li>BAO VE DICH THAN CHOT (operatorId khac null) -> LUON ghi. Do la hanh dong cua
     *       con nguoi, khong bao gio la nhieu cua camera.</li>
     * </ul>
     *
     * <p>Sau khi da ghi ALLOWED thi ALLOWED lap lai cung khong ghi nua: cung mot luot.
     *
     * <p>compute() la diem noi tiep hoa — hai khung bay cung luc cua cung mot nguoi khong
     * duoc cung thay "chua co luot nao" roi cung ghi. KHONG goi mang hay cham DB ben
     * trong no (no giu khoa bin cua ConcurrentHashMap); viec ghi nam ngoai, o
     * ghiNeuChuaTrung. Cung ly le voi moHoacDungLaiLuotCho.
     *
     * @return quyet dinh, KEM trang thai cu cua khoa de {@link #khoiPhucDanhDau} lui lai
     *         duoc neu luot ghi that bai.
     */
    private QuyetDinhGhi duocGhi(String ma, String gate, String direction,
                                 String decision, UUID operatorId) {
        boolean[] ghi = new boolean[1];
        LuotDangMo[] truoc = new LuotDangMo[1];
        luotGanNhat.compute(khoaGop(ma, gate, direction), (k, cu) -> {
            truoc[0] = cu;
            // Het nghi chi mo luot moi cho mot lan CHO VAO nua — khung nhoe DENIED cua nguoi
            // van dung do khong duoc thanh mot dong tu choi.
            boolean luotMoi = cu == null || luotDaTan(ma, cu)
                    || (AccessEvent.DECISION_ALLOWED.equals(decision) && hetNghiSauChoPhep(cu));
            ghi[0] = operatorId != null                       // nguoi quyet: khong bao gio la nhieu
                    || luotMoi                                // luot di qua moi: dong dau tien
                    || cu.ketQuaDaGhi() == null               // luot mo bang the cho, chua ghi gi
                    || (AccessEvent.DECISION_DENIED.equals(cu.ketQuaDaGhi())
                        && AccessEvent.DECISION_ALLOWED.equals(decision));
            Instant now = Instant.now();
            return ghi[0]
                    ? new LuotDangMo(now, decision, now)
                    : new LuotDangMo(now, cu.ketQuaDaGhi(), cu.ghiLuc());
        });
        donLuotDaTan();
        return new QuyetDinhGhi(ghi[0], truoc[0]);
    }

    /**
     * Ghi nhan mot lan THAY nguoi nay ma khong ghi dong nhat ky nao — dung cho nhanh
     * HOI_BAO_VE va nhanh "da dinh doat", hai nhanh co y khong ghi access_event.
     *
     * <p>Thieu buoc nay thi mot nguoi dung yen cho bao ve chot se tu lam luot cua minh
     * het han, va khung hinh ngay sau do mo mot luot moi — dung lai cai loi vua sua.
     */
    private void chamLanThay(String residentId, String gate, String direction) {
        String ma = residentId == null ? AccessEvent.IDENTIFIER_UNKNOWN : residentId;
        luotGanNhat.compute(khoaGop(ma, gate, direction), (k, cu) -> cu == null || luotDaTan(ma, cu)
                ? new LuotDangMo(Instant.now(), null, null)
                : new LuotDangMo(Instant.now(), cu.ketQuaDaGhi(), cu.ghiLuc()));
        donLuotDaTan();
    }

    /** Roi khoi camera lau hon cua so chong lap -> lan quay lai la mot luot di qua khac. */
    private boolean luotDaTan(LuotDangMo luot) {
        return luotDaTan(null, luot);
    }

    /** Nguoi la canh bao lai nhanh hon, nhung van tranh keu lap cho cung mot khung hinh. */
    private boolean luotDaTan(String ma, LuotDangMo luot) {
        // Dang trong thoi gian nghi sau mot lan cho vao: roi camera roi quay lai van la
        // luot cu — khong bao xanh, khong mo cua lai.
        if (dangNghiSauChoPhep(luot)) {
            return false;
        }
        long cuaSo = AccessEvent.IDENTIFIER_UNKNOWN.equals(ma)
                ? cuaSoNguoiLaGiay : cuaSoChongLapGiay;
        return luot.lanThayCuoi().isBefore(Instant.now().minusSeconds(cuaSo));
    }

    private boolean dangNghiSauChoPhep(LuotDangMo luot) {
        return AccessEvent.DECISION_ALLOWED.equals(luot.ketQuaDaGhi()) && luot.ghiLuc() != null
                && luot.ghiLuc().isAfter(Instant.now().minusSeconds(nghiSauChoPhepGiay));
    }

    /** Het thoi gian nghi: lan thay ke tiep la luot moi, du nguoi van dung yen truoc camera. */
    private boolean hetNghiSauChoPhep(LuotDangMo luot) {
        return AccessEvent.DECISION_ALLOWED.equals(luot.ketQuaDaGhi()) && luot.ghiLuc() != null
                && !dangNghiSauChoPhep(luot);
    }

    /** Don ngay trong luong ghi, khoi can mot job nen rieng — cung ly le voi donChoXacNhanHetHan. */
    private void donLuotDaTan() {
        luotGanNhat.entrySet().removeIf(e -> {
            String ma = e.getKey().split("\\|", 2)[0];
            return luotDaTan(ma, e.getValue());
        });
    }

    /**
     * Mo mot luot cho bao ve chot, hoac DUNG LAI luot con hieu luc cua cung
     * (residentId, gate, direction). Tra ve pendingId de kiosk gui lai.
     *
     * <p>Sinh mot UUID moi cho moi khung la goc cua loi "bang cho chot ngap the trung":
     * kiosk ban ~2 khung/giay nen mot nguoi dung 10 giay mo 20 luot cho. Giao dien khu
     * trung theo pendingId, nen tra lai dung id cu la mot the duy nhat.
     *
     * <p>GIU NGUYEN muc cho cu khi dung lai — khong cap nhat diem, ho so hay thoi diem
     * theo khung moi. Diem va anh phai la cua dung khoanh khac da sinh ra luot cho nay;
     * bao ve dang nhin anh cat tu khung do, con diem ghi vao nhat ky lai doc tu muc cho.
     * Cap nhat theo khung sau la de bao ve nhin mot anh ma chot tren mot diem khac.
     *
     * <p>CANH TRANH: hai khung gan nhau co the cung chay vao day. "Tim roi tao neu chua
     * co" la hai thao tac, nen tren dangCho khong thoi thi ca hai van lot va mo hai luot.
     * compute() tren chiMucDangCho la diem noi tiep hoa duy nhat: voi mot khoa gop, chi
     * mot luong chay ham nay mot luc. KHONG goi mang ben trong compute (no giu khoa bin
     * cua ConcurrentHashMap) — vi vay ho so duoc tra TRUOC va bo di neu hoa ra la dung lai.
     *
     * <p>dangCho.put nam TRONG compute, tuc luon xong truoc khi id moi lo ra o
     * chiMucDangCho — nho the buoc don rac khong bao gio thay mot id "mo coi".
     */
    private UUID moHoacDungLaiLuotCho(String residentId, String gate, String direction,
                                      double similarity, double liveness,
                                      AccessDto.ResidentLookup hoSo, UUID cameraId, String lyDo) {
        return chiMucDangCho.compute(khoaGop(residentId, gate, direction), (k, cu) -> {
            ChoXacNhan luotCu = cu == null ? null : dangCho.get(cu);
            // Con trong dangCho VA con han thi dung lai. Da chot (xacNhan da remove) hoac
            // da qua TTL thi la mot luot moi that su.
            if (luotCu != null && !hetHan(luotCu)) {
                return cu;
            }
            UUID moi = UUID.randomUUID();
            dangCho.put(moi, new ChoXacNhan(residentId, gate, direction,
                    similarity, liveness, Instant.now(), hoSo, cameraId, lyDo));
            return moi;
        });
    }

    /**
     * Khung truoc rot vao vung giua (mo luot cho), khung sau du diem tu cho qua: cua da mo,
     * the cho bao ve chot khong con nghia — dong luot cho va phat face.decided de moi man
     * hinh go the. Khong ghi them dong nao: dong ALLOWED cua khung sau da la su kien that.
     */
    private void dongLuotChoDaChoQua(String residentId, String gate, String direction) {
        if (residentId == null) return;
        UUID id = chiMucDangCho.remove(khoaGop(residentId, gate, direction));
        if (id != null && dangCho.remove(id) != null) {
            publisher.publishEvent(new FaceDecided(id.toString(), "ALLOWED"));
        }
    }

    /** Mot cong khac hay mot chieu khac la mot su kien ra vao KHAC, nen ca hai nam trong khoa. */
    private static String khoaGop(String residentId, String gate, String direction) {
        return residentId + "|" + gate + "|" + direction;
    }

    /**
     * Ho so cu dan, uu tien lay tu bo dem. residentId null -> khong nhan ra ai thi khong
     * co gi de tra, va cung khong duoc goi mang.
     *
     * <p>VI SAO CAN DEM: nhanDang tra ten cho MOI quyet dinh, ma kiosk ban ~2 khung/giay —
     * tra thang moi khung la 2 luot goi mang moi giay sang residence-service suot thoi
     * gian mot nguoi dung truoc camera. Voi bo dem, mot nguoi dung 10 giay (20 khung) ton
     * DUNG MOT luot goi, bang dung so luot cua ban truoc do chi nhanh hoi bao ve tra ten.
     *
     * <p>KHONG dem luot tra TRUOT (traHoSoCuDan tra null khi residence-service chet): dem
     * null la bien mot loi thoang qua thanh loi dinh suot TTL — residence song lai roi ma
     * moi dong nhat ky van khuyet ten. Doi lai, trong luc residence dang chet thi moi
     * khung deu thu lai va chiu tron timeout cua lan goi hong; do la gia phai tra de bo
     * dem khong bao gio giu mot cai sai.
     *
     * <p>Khoa la residentId: mot muc dem dung chung cho moi nguoi la gan ten nguoi nay
     * cho nguoi khac — sai kieu do nguy hiem hon han la khong co ten.
     *
     * <p>Doc-roi-ghi o day KHONG nguyen tu, va co y the: dua nhau thi xau nhat la hai
     * luong cung tra mot lan, vo hai. Khong dat luot goi mang trong computeIfAbsent vi no
     * giu khoa bin cua ConcurrentHashMap suot ca luot goi mang.
     */
    private AccessDto.ResidentLookup hoSoCuaCuDan(String residentId) {
        if (residentId == null) {
            return null;
        }
        HoSoDaTra daCo = demHoSo.get(residentId);
        if (daCo != null && !demHetHan(daCo)) {
            return daCo.hoSo();
        }
        AccessDto.ResidentLookup hoSo = traHoSoCuDan(residentId);
        if (hoSo != null) {
            demHoSo.put(residentId, new HoSoDaTra(hoSo, Instant.now()));
            donDemHoSoHetHan();
        }
        return hoSo;
    }

    private boolean demHetHan(HoSoDaTra muc) {
        return muc.layLuc().isBefore(Instant.now().minusSeconds(ttlDemHoSoGiay));
    }

    /**
     * Don muc dem qua han ngay trong luong ghi, khoi can mot job nen rieng — cung ly le
     * nhu donChoXacNhanHetHan. Cu dan chuyen di hay doi can ho thi muc cu phai tan.
     */
    private void donDemHoSoHetHan() {
        demHoSo.entrySet().removeIf(e -> demHetHan(e.getValue()));
    }

    private boolean hetHan(ChoXacNhan cho) {
        return cho.taoLuc().isBefore(Instant.now().minusSeconds(ttlChoXacNhanGiay));
    }

    /** Don rac ngay trong luong ghi, khoi can mot job nen rieng. */
    private void donChoXacNhanHetHan() {
        dangCho.entrySet().removeIf(e -> hetHan(e.getValue()));
        // Chi muc phu tro toi khoa da het han hoac da chot xong -> bo, khong de no phinh mai.
        chiMucDangCho.values().removeIf(id -> !dangCho.containsKey(id));
    }

    /** Thieu truong hoac sai kieu -> 0: diem 0 chi dan toi tu choi, khong bao gio cho qua. */
    private static double so(Object x) {
        return x instanceof Number n ? n.doubleValue() : 0d;
    }

    private static double lamTron(double x) {
        return Math.round(x * 10000d) / 10000d;
    }

    /**
     * Goi residence-service lay ten/can ho/trang thai theo resident_id. Tach thanh
     * phuong thuc rieng de test @Spy chan dung MOT cho nay.
     *
     * <p>Day la luot goi MANG THAT. Ma nghiep vu KHONG goi thang vao day ma di qua
     * hoSoCuaCuDan (co bo dem); nho the, dem so lan chay ham nay chinh la dem so luot
     * goi sang residence-service.
     *
     * <p>FAIL-SOFT, NGUOC HAN goiAiNhanDang: residence-service chet, tra 404 hay tra
     * rac thi nuot loi, ghi log va tra null. Ten chi la thong tin ho tro — thieu no
     * bao ve van chot duoc bang anh, con de loi lan ra la mat ca luot quet lan
     * pendingId cua nguoi dang dung truoc cong. Bat Exception chu khong chi
     * RestClientException: 404 tu residence cung la mot luot tra khong ra nguoi.
     */
    public AccessDto.ResidentLookup traHoSoCuDan(String residentId) {
        if (residentId == null) return null;
        try {
            return residenceClient.get()
                    .uri(residenceUri + "/resident/internal/security/residents/{id}", residentId)
                    .retrieve()
                    .body(AccessDto.ResidentLookup.class);
        } catch (Exception e) {
            log.warn("Khong tra duoc ho so cu dan {}: {}", residentId, e.toString());
            return null;
        }
    }

    /**
     * Goi ai-service. Tach thanh phuong thuc rieng de test @Spy chan dung MOT cho
     * nay, con toan bo logic quyet dinh, chong lap va ghi log deu chay that.
     *
     * <p>ai-service chet -> FAIL-CLOSED: nem loi, KHONG tu cho qua va KHONG ghi
     * access_event (khong co danh tinh thi khong co gi de ghi). Kiosk hien loi de
     * bao ve chuyen sang quy trinh tay.
     */
    @SuppressWarnings("unchecked")
    public List<MatNhanDuoc> goiAiNhanDang(byte[] anh, String tenFile) {
        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("image", new ByteArrayResource(anh) {
            @Override public String getFilename() { return tenFile; }
        });

        Map<String, Object> kq;
        try {
            kq = aiClient.post()
                    .uri(aiUri + "/api/v1/ai/face/identify")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(than)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            log.error("Goi ai-service nhan dang that bai: {}", e.getMessage());
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dich vu nhan dien khuon mat khong phan hoi — chuyen sang kiem tra tay");
        }

        List<MatNhanDuoc> ra = new ArrayList<>();
        Object tho = kq == null ? null : kq.get("faces");
        if (!(tho instanceof List<?> ds)) return ra;
        for (Object o : ds) {
            if (!(o instanceof Map<?, ?> m)) continue;
            List<?> box = m.get("bbox") instanceof List<?> b ? b : List.of(0, 0, 0, 0);
            int[] bbox = new int[4];
            for (int i = 0; i < 4 && i < box.size(); i++) {
                bbox[i] = ((Number) box.get(i)).intValue();
            }
            Object rid = m.get("resident_id");
            ra.add(new MatNhanDuoc(bbox,
                    rid == null ? null : String.valueOf(rid),
                    so(m.get("similarity")), so(m.get("liveness"))));
        }
        return ra;
    }
}
