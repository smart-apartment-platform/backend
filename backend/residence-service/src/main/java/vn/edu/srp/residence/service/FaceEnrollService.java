package vn.edu.srp.residence.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.FaceEnrollRejectedException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Dang ky khuon mat cho cu dan.
 *
 * <p>residence-service so huu QUYEN dang ky, khong so huu du lieu sinh trac: vector
 * nam o schema `ai` do ai-service giu (spec muc 2). O day chi giu hai co hien thi.
 *
 * <p>BAT BIEN AN NINH: resident_id gui sang ai-service LUON lay tu
 * residents.findByUserId(userId), tuc tu header X-User-Id ma gateway dat sau khi
 * verify JWT. KHONG BAO GIO nhan resident_id tu than request — nhan la cu dan bat
 * ky dang ky duoc khuon mat minh vao ho so nguoi khac.
 */
@Service
public class FaceEnrollService {

    private static final Logger log = LoggerFactory.getLogger(FaceEnrollService.class);

    // ai-service da tu chan toi da 5 anh; day la luoi phong thu DOC LAP cua
    // residence-service — khong duoc tin mu quang gia tri "enrolled" tu xa (Loi 3).
    private static final int SO_ANH_TOI_THIEU = 3;
    private static final int SO_ANH_TOI_DA = 5;

    private final ResidentRepository residents;
    private final RestClient aiClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${ai.service.face-url:http://localhost:8000/api/v1/ai/face}")
    private String faceUrl;

    FaceEnrollService(ResidentRepository residents,
                       @Value("${ai.service.timeout-ms:5000}") int timeoutMs) {
        this.residents = residents;
        // Khong duoc de RestClient.create() mac dinh (khong timeout): ai-service treo la
        // giu vo thoi han mot request o day. 5s mac dinh vi dang ky toi da 5 anh, moi anh
        // mot luot suy luan model (xem application.yml, ai.service.timeout-ms).
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(timeoutMs);
        rf.setReadTimeout(timeoutMs);
        this.aiClient = RestClient.builder().requestFactory(rf).build();
    }

    private Resident hoSo(UUID userId) {
        return residents.findByUserId(userId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
    }

    @Transactional(readOnly = true)
    public FaceEnrollResult dem(UUID userId) {
        return dem(hoSo(userId));
    }

    /** Ho so da duoc ben goi xac minh quyen (vd chu ho xem thanh vien). */
    public FaceEnrollResult dem(Resident r) {
        return new FaceEnrollResult(r.getFaceEnrolledCount(), List.of(), 0.0, r.getFaceEnrolledAt());
    }

    // KHONG @Transactional o day: goiAi() ben trong goi mang THAT SU toi ai-service, co the
    // treo toi ai.service.timeout-ms (mac dinh 5s). Neu giu @Transactional, Spring se giu
    // nguyen mot connection Hikari tu luc doc ho so den luc luu xong — nhieu request cung
    // treo se can kiet pool (dung dieu Loi 2 canh bao). Thay vao do: doc ho so (transaction
    // rieng, ngan, cua findByUserId ben trong hoSo()), goi mang NGOAI moi transaction, roi
    // residents.save(r) (JpaRepository.save tu mo transaction rieng cho lan ghi). DUNG xoa
    // comment nay de "don dep" gan lai @Transactional cho dangKy/xoa.
    public FaceEnrollResult dangKy(UUID userId, List<MultipartFile> anh) {
        return dangKy(hoSo(userId), anh, userId);
    }

    public FaceEnrollResult dangKyStrict(UUID userId, List<MultipartFile> anh) {
        return dangKyStrict(hoSo(userId), anh, userId);
    }

    /**
     * Loi dung chung cho /me va cho chu ho dang ky thay thanh vien. Ben goi PHAI da xac
     * minh actorUserId co quyen tren ho so r — o day khong kiem lai.
     */
    public FaceEnrollResult dangKy(Resident r, List<MultipartFile> anh, UUID actorUserId) {
        return dangKyPolicy(r, anh, actorUserId, false);
    }

    public FaceEnrollResult dangKyStrict(Resident r, List<MultipartFile> anh, UUID actorUserId) {
        return dangKyPolicy(r, anh, actorUserId, true);
    }

    private FaceEnrollResult dangKyPolicy(Resident r, List<MultipartFile> anh, UUID actorUserId, boolean strict) {
        Map<String, Object> kq = goiAi(() -> strict ? goiAiDangKyStrict(r.getId().toString(), anh) : goiAiDangKy(r.getId().toString(), anh));

        int soLuong = kiemSoLuong(((Number) kq.getOrDefault("enrolled", 0)).intValue());
        double diem = ((Number) kq.getOrDefault("quality_avg", 0)).doubleValue();
        Instant luc = Instant.now();
        r.setFaceEnrolled(soLuong, luc);
        r.setFaceEnrolledBy(actorUserId);
        residents.save(r);

        log.info("Cu dan {} dang ky {} anh khuon mat", r.getId(), soLuong);
        return new FaceEnrollResult(soLuong, docLoai(kq), diem, luc);
    }

    // Xem chu thich tai dangKy() — cung ly do khong @Transactional.
    public int xoa(UUID userId) {
        return xoa(hoSo(userId));
    }

    /** Ho so da duoc ben goi xac minh quyen. */
    public int xoa(Resident r) {
        Map<String, Object> kq = goiAi(() -> goiAiXoa(r.getId().toString()));

        r.setFaceEnrolled(0, null);
        residents.save(r);
        return ((Number) kq.getOrDefault("deleted", 0)).intValue();
    }

    /**
     * Kiem tra nhanh MOT anh truoc khi cu dan bam dang ky: chuyen thang sang ai-service
     * va tra nguyen than ({@code ok, reason, faces, yaw, angle, brightness, quality}) de
     * giao dien huong dan chinh tu the. Khong ghi gi vao ho so.
     *
     * <p>Xem chu thich tai dangKy() — cung ly do khong @Transactional.
     *
     * <p>BAT BIEN AN NINH: endpoint nay khong can resident_id de goi ai-service, nhung VAN
     * tra ho so qua residents.findByUserId(userId) truoc. Bo buoc do la mo mot duong cho
     * tai khoan chua co ho so cu dan day anh sang ai-service — dong nhat voi dem()/dangKy().
     */
    public Map<String, Object> kiemTraAnh(UUID userId, MultipartFile anh) {
        hoSo(userId);
        return kiemTraAnh(anh);
    }

    public Map<String, Object> kiemTraAnhStrict(UUID userId, MultipartFile anh) {
        hoSo(userId);
        return kiemTraAnhStrict(anh);
    }

    public Map<String, Object> kiemTraAnhStrict(MultipartFile anh) {
        return goiAi(() -> goiAiKiemTraPolicy(anh, true));
    }

    /** Ben goi PHAI da xac minh nguoi goi co ho so / co quyen tren ho so dich. */
    public Map<String, Object> kiemTraAnh(MultipartFile anh) {
        return goiAi(() -> goiAiKiemTra(anh));
    }

    /**
     * Xoa vector cua mot ho so khi thanh vien bi loai khoi so ho. Idempotent phia
     * ai-service (0 neu chua dang ky). Moi loi deu la 503: ben goi chua doi DB, chi can
     * biet "chua xoa duoc, thu lai".
     */
    public void xoaEmbedding(UUID residentId) {
        try {
            goiAiXoa(residentId.toString());
        } catch (RestClientException e) {
            log.error("Xoa khuon mat cua ho so {} that bai: {}", residentId, e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dich vu nhan dien khuon mat tam thoi khong dung duoc, thu lai sau");
        }
    }

    // --- goi mang toi ai-service --------------------------------------------

    /** Tach rieng de test @Spy chan dung MOT cho nay, con logic chay that. */
    Map<String, Object> goiAiDangKy(String residentId, List<MultipartFile> anh) {
        return goiAiDangKyPolicy(residentId, anh, false);
    }

    Map<String, Object> goiAiDangKyStrict(String residentId, List<MultipartFile> anh) {
        return goiAiDangKyPolicy(residentId, anh, true);
    }

    private Map<String, Object> goiAiDangKyPolicy(String residentId, List<MultipartFile> anh, boolean strict) {
        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("resident_id", residentId);
        than.add("strict_registration", Boolean.toString(strict));
        for (MultipartFile f : anh) {
            than.add("images", phanAnh(f));
        }
        return aiClient.post()
                .uri(faceUrl + "/enroll")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(than)
                .retrieve()
                .body(Map.class);
    }

    /** Tach rieng de test @Spy chan dung MOT cho nay, con logic chay that. */
    Map<String, Object> goiAiXoa(String residentId) {
        return aiClient.delete()
                .uri(faceUrl + "/" + residentId)
                .retrieve()
                .body(Map.class);
    }

    /** Tach rieng de test @Spy chan dung MOT cho nay, con logic chay that. */
    Map<String, Object> goiAiKiemTra(MultipartFile anh) {
        return goiAiKiemTraPolicy(anh, false);
    }

    private Map<String, Object> goiAiKiemTraPolicy(MultipartFile anh, boolean strict) {
        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("strict_registration", Boolean.toString(strict));
        than.add("image", phanAnh(anh));
        return aiClient.post()
                .uri(faceUrl + "/check")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(than)
                .retrieve()
                .body(Map.class);
    }

    // --- phu tro ----------------------------------------------------------

    private ByteArrayResource phanAnh(MultipartFile f) {
        try {
            byte[] noiDung = f.getBytes();
            return new ByteArrayResource(noiDung) {
                @Override public String getFilename() {
                    return f.getOriginalFilename() == null ? "anh.jpg" : f.getOriginalFilename();
                }
            };
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khong doc duoc anh gui len");
        }
    }

    @SuppressWarnings("unchecked")
    private List<FaceEnrollResult.Rejected> docLoai(Map<String, Object> kq) {
        Object tho = kq.get("rejected");
        if (!(tho instanceof List<?> ds)) return List.of();
        List<FaceEnrollResult.Rejected> ra = new ArrayList<>();
        for (Object o : ds) {
            if (o instanceof Map<?, ?> raw) {
                Map<String, Object> m = (Map<String, Object>) raw;
                ra.add(new FaceEnrollResult.Rejected(
                        ((Number) m.getOrDefault("index", 0)).intValue(),
                        String.valueOf(m.getOrDefault("reason", ""))));
            }
        }
        return ra;
    }

    /** Ep gia tri "enrolled" tu ai-service vao khoang hop le truoc khi ghi vao SMALLINT. */
    private int kiemSoLuong(int soLuong) {
        if (soLuong < SO_ANH_TOI_THIEU || soLuong > SO_ANH_TOI_DA) {
            log.error("ai-service tra ve enrolled={} nam ngoai khoang hop le [{}, {}]",
                    soLuong, SO_ANH_TOI_THIEU, SO_ANH_TOI_DA);
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "ai-service tra ve du lieu khong hop le, khong the dang ky khuon mat");
        }
        return soLuong;
    }

    /**
     * ai-service chet thi KHONG duoc nuot thanh 200 rong. Cu dan phai biet la
     * chua dang ky duoc, khong phai tuong da xong.
     *
     * <p>Tach hai loai loi: {@link HttpStatusCodeException} (ai-service con song, TU CHOI
     * co than JSON — vi du 422 "chi 0/3 anh dat yeu cau") phai giu nguyen ma trang thai va
     * danh sach rejected cho client; {@link RestClientException} con lai (khong ket noi
     * duoc, timeout) moi la truong hop dich vu thuc su khong dung duoc, giu 503 nhu cu.
     */
    private <T> T goiAi(java.util.function.Supplier<T> viec) {
        try {
            return viec.get();
        } catch (HttpStatusCodeException e) {
            throw dichLoiTuChoi(e);
        } catch (RestClientException e) {
            log.error("Goi ai-service that bai: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dich vu nhan dien khuon mat tam thoi khong dung duoc, thu lai sau");
        }
    }

    @SuppressWarnings("unchecked")
    private FaceEnrollRejectedException dichLoiTuChoi(HttpStatusCodeException e) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == null) status = HttpStatus.BAD_GATEWAY;
        // Ranh gioi QUAN TRONG: 4xx la ai-service CON SONG va TU CHOI vi du lieu cu dan gui
        // (anh khong dat yeu cau) — giu nguyen status de client biet ma sua. 5xx la ai-service
        // TU HONG (bug/crash noi bo cua no) — day la loi dich vu phu thuoc, KHONG PHAI loi cua
        // residence-service va cung KHONG PHAI loi cua cu dan, nen KHONG duoc forward nguyen
        // xi ma phai ep ve 502. DUNG "don gian hoa" lai thanh forward tat ca status.
        if (status.is5xxServerError()) status = HttpStatus.BAD_GATEWAY;
        String than = e.getResponseBodyAsString();
        try {
            Map<String, Object> kq = objectMapper.readValue(than, Map.class);
            String detail = String.valueOf(kq.getOrDefault("detail", e.getMessage()));
            return new FaceEnrollRejectedException(status, detail, docLoai(kq));
        } catch (Exception loiDocThan) {
            log.error("ai-service tra ma {} nhung than khong doc duoc JSON: {}", e.getStatusCode(), than);
            return new FaceEnrollRejectedException(status, e.getMessage(), List.of());
        }
    }
}
