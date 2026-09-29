package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

    private final ResidentRepository residents;
    private final RestClient aiClient = RestClient.create();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${ai.service.face-url:http://localhost:8000/api/v1/ai/face}")
    private String faceUrl;

    FaceEnrollService(ResidentRepository residents) {
        this.residents = residents;
    }

    private Resident hoSo(UUID userId) {
        return residents.findByUserId(userId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
    }

    @Transactional(readOnly = true)
    public FaceEnrollResult dem(UUID userId) {
        Resident r = hoSo(userId);
        return new FaceEnrollResult(r.getFaceEnrolledCount(), List.of(), 0.0, r.getFaceEnrolledAt());
    }

    @Transactional
    public FaceEnrollResult dangKy(UUID userId, List<MultipartFile> anh) {
        Resident r = hoSo(userId);

        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("resident_id", r.getId().toString());
        for (MultipartFile f : anh) {
            than.add("images", phanAnh(f));
        }

        Map<String, Object> kq = goiAi(() -> aiClient.post()
                .uri(faceUrl + "/enroll")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(than)
                .retrieve()
                .body(Map.class));

        int soLuong = ((Number) kq.getOrDefault("enrolled", 0)).intValue();
        double diem = ((Number) kq.getOrDefault("quality_avg", 0)).doubleValue();
        Instant luc = Instant.now();
        r.setFaceEnrolled(soLuong, luc);

        log.info("Cu dan {} dang ky {} anh khuon mat", r.getId(), soLuong);
        return new FaceEnrollResult(soLuong, docLoai(kq), diem, luc);
    }

    @Transactional
    public int xoa(UUID userId) {
        Resident r = hoSo(userId);

        Map<String, Object> kq = goiAi(() -> aiClient.delete()
                .uri(faceUrl + "/" + r.getId())
                .retrieve()
                .body(Map.class));

        r.setFaceEnrolled(0, null);
        return ((Number) kq.getOrDefault("deleted", 0)).intValue();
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
