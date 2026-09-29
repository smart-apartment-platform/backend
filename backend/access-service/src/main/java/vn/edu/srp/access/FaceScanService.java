package vn.edu.srp.access;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quet mat tai cong: nhan dang, ra quyet dinh, ghi nhat ky.
 *
 * <p>Day la NOI DUY NHAT ra quyet dinh cho vao hay chan. ai-service chi tra
 * similarity va liveness tho; moi nguong nam o day va deu cau hinh duoc.
 *
 * <p>Kiosk KHONG duoc tu quyet: no gui khung hinh len va nhan ket qua ve. Khi roi
 * vao vung giua, diem duoc luu PHIA MAY CHU va bao ve chi gui lai mot pendingId —
 * kiosk khong the tu bao "toi duoc 0.99 diem".
 */
@Service
public class FaceScanService {

    private static final Logger log = LoggerFactory.getLogger(FaceScanService.class);

    /** Mot khuon mat ai-service nhan duoc trong khung hinh. */
    public record MatNhanDuoc(int[] bbox, String residentId, double similarity, double liveness) { }

    /** Trang thai cho bao ve chot, giu trong bo nho. hoSo co the null neu tra that bai. */
    private record ChoXacNhan(String residentId, String gate, String direction,
                              double similarity, double liveness, Instant taoLuc,
                              AccessDto.ResidentLookup hoSo) { }

    private final AccessEventRepository events;
    private final RestClient aiClient = RestClient.create();
    private final RestClient residenceClient;
    private final Map<UUID, ChoXacNhan> dangCho = new ConcurrentHashMap<>();

    @Value("${services.ai-uri:http://localhost:8000}")
    private String aiUri;
    @Value("${services.residence-uri:http://localhost:8082}")
    private String residenceUri;
    @Value("${face.threshold.auto-allow:0.55}")
    private double nguongChoPhep;
    @Value("${face.threshold.ask-guard:0.40}")
    private double nguongHoiBaoVe;
    @Value("${face.threshold.liveness:0.60}")
    private double nguongLiveness;
    @Value("${face.dedupe-window-seconds:30}")
    private long cuaSoChongLapGiay;
    @Value("${face.pending-ttl-seconds:120}")
    private long ttlChoXacNhanGiay;

    FaceScanService(AccessEventRepository events,
                    @Value("${residence.lookup-timeout-ms:2000}") int residenceTimeoutMs) {
        this.events = events;
        // KHONG dung RestClient.create() tran (khong timeout): residence-service treo
        // la giu vo thoi han mot luot quet co nguoi dang dung cho truoc cong. 2s vi day
        // chi la mot truy van theo khoa chinh — lau hon the thi thieu ten con hon treo.
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(residenceTimeoutMs);
        rf.setReadTimeout(residenceTimeoutMs);
        this.residenceClient = RestClient.builder().requestFactory(rf).build();
    }

    // --- nhan dang --------------------------------------------------------

    public List<AccessDto.FaceResult> nhanDang(byte[] anh, String tenFile,
                                               String gate, String direction) {
        FaceDecision.Nguong nguong =
                new FaceDecision.Nguong(nguongChoPhep, nguongHoiBaoVe, nguongLiveness);

        List<AccessDto.FaceResult> ra = new ArrayList<>();
        for (MatNhanDuoc m : goiAiNhanDang(anh, tenFile)) {
            FaceDecision.KetLuan kl =
                    FaceDecision.quyetDinh(m.residentId(), m.similarity(), m.liveness(), nguong);

            String pendingId = null;
            String decision;
            AccessDto.ResidentLookup hoSo = null;
            if (kl.ketQua() == FaceDecision.KetQua.HOI_BAO_VE) {
                // Tra ten CHI o nhanh nay. Kiosk ban ~2 khung/giay: tra cho moi khung la
                // 2 luot goi mang moi giay sang residence-service, dung thu ma ban doc
                // cuc bo sinh ra de tranh. PENDING thi hiem va luon co mot nguoi dang
                // dung cho quyet dinh, nen mot luot goi o day la xung dang.
                hoSo = traHoSoCuDan(m.residentId());
                // CHUA ghi access_event: chua ai chot thi chua co su kien ra vao nao.
                UUID khoa = UUID.randomUUID();
                dangCho.put(khoa, new ChoXacNhan(m.residentId(), gate, direction,
                        m.similarity(), m.liveness(), Instant.now(), hoSo));
                donChoXacNhanHetHan();
                pendingId = khoa.toString();
                decision = "PENDING";
            } else {
                decision = kl.ketQua() == FaceDecision.KetQua.CHO_PHEP ? "ALLOWED" : "DENIED";
                ghiNeuChuaTrung(m.residentId(), gate, direction, decision, kl.lyDo(),
                        (float) m.similarity(), null, null);
            }

            ra.add(new AccessDto.FaceResult(m.bbox(), m.residentId(),
                    lamTron(m.similarity()), lamTron(m.liveness()),
                    decision, kl.lyDo(), pendingId,
                    hoSo == null ? null : hoSo.fullName(),
                    hoSo == null ? null : hoSo.apartmentCode(),
                    hoSo == null ? null : hoSo.status()));
        }
        return ra;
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
        ghiNeuChuaTrung(cho.residentId(), cho.gate(), cho.direction(), decision, lyDo,
                (float) cho.similarity(), operatorId, cho.hoSo());

        AccessDto.ResidentLookup hoSo = cho.hoSo();
        return new AccessDto.FaceResult(null, cho.residentId(),
                lamTron(cho.similarity()), lamTron(cho.liveness()), decision, lyDo, null,
                hoSo == null ? null : hoSo.fullName(),
                hoSo == null ? null : hoSo.apartmentCode(),
                hoSo == null ? null : hoSo.status());
    }

    // --- phu tro ----------------------------------------------------------

    /**
     * Ghi mot dong nhat ky, tru khi da co dong giong het trong cua so chong lap.
     *
     * <p>Kiosk ban ~2 khung/giay nen mot nguoi dung 10 giay sinh khoang 20 dong
     * giong het. Ap cho CA dong tu choi — ly le "moi lan tu choi deu phai ghi" cua
     * ScanService khong chuyen sang day duoc, vi o do moi lan quet la mot hanh
     * dong cua con nguoi con o day kiosk tu ban.
     *
     * <p>BAT BUOC di qua AccessEvent.faceScan(...): constructor tran cua AccessEvent
     * khong dat gate lan match_score, dung no la ghi thieu dung hai cot cua V6.
     */
    private void ghiNeuChuaTrung(String residentId, String gate, String direction,
                                 String decision, String lyDo, Float diem, UUID operatorId,
                                 AccessDto.ResidentLookup hoSo) {
        String ma = residentId == null ? AccessEvent.IDENTIFIER_UNKNOWN : residentId;
        Instant tu = Instant.now().minusSeconds(cuaSoChongLapGiay);
        if (events.daGhiGanDay(ma, gate, direction, decision, tu)) {
            return;
        }
        // hoSo chi co o luong bao ve chot; nhanDang tra null va AccessEvent.faceScan tu
        // dat SUBJECT_NAME_UNKNOWN nhu truoc.
        events.saveAndFlush(AccessEvent.faceScan(ma,
                hoSo == null ? null : hoSo.fullName(),
                hoSo == null ? null : hoSo.apartmentCode(),
                direction, decision, lyDo, diem, gate, operatorId));
    }

    private boolean hetHan(ChoXacNhan cho) {
        return cho.taoLuc().isBefore(Instant.now().minusSeconds(ttlChoXacNhanGiay));
    }

    /** Don rac ngay trong luong ghi, khoi can mot job nen rieng. */
    private void donChoXacNhanHetHan() {
        dangCho.entrySet().removeIf(e -> hetHan(e.getValue()));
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
     * <p>FAIL-SOFT, NGUOC HAN goiAiNhanDang: residence-service chet, tra 404 hay tra
     * rac thi nuot loi, ghi log va tra null. Ten chi la thong tin ho tro — thieu no
     * bao ve van chot duoc bang anh, con de loi lan ra la mat ca luot quet lan
     * pendingId cua nguoi dang dung truoc cong. Bat Exception chu khong chi
     * RestClientException: 404 tu residence cung la mot luot tra khong ra nguoi.
     */
    AccessDto.ResidentLookup traHoSoCuDan(String residentId) {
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
    List<MatNhanDuoc> goiAiNhanDang(byte[] anh, String tenFile) {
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
