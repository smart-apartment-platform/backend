package vn.edu.srp.residence.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.CccdOcrResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Duration;
import java.time.format.ResolverStyle;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;

/**
 * Giao tiep voi AI Service (PaddleOCR) de OCR anh CCCD.
 */
@Service
public class OcrService {

    private static final Logger log = LoggerFactory.getLogger(OcrService.class);

    /** Dinh dang ngay tra ve: dd/MM/yyyy */
    private static final DateTimeFormatter CCCD_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private final String aiServiceUrl;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public OcrService(
            @Value("${ai.service.url:http://localhost:8000/ocr/cccd}") String aiServiceUrl,
            ObjectMapper objectMapper) {
        this(aiServiceUrl, objectMapper, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
    }

    OcrService(String aiServiceUrl, ObjectMapper objectMapper, HttpClient httpClient) {
        this.aiServiceUrl = aiServiceUrl;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    /**
     * Gui mot mat CCCD den dich vu OCR va tra ve ket qua.
     *
     * @param image Anh CCCD tu Frontend (jpg/png/webp, toi da 5 MB)
     * @return Thong tin CCCD doc duoc
     * @throws ApiException neu dich vu OCR loi, hoac khong doc duoc anh
     */
    public CccdOcrResult ocr(MultipartFile image) {
        return ocr(image, "front");
    }

    /** OCR mat truoc va mat sau, sau do gop cac truong vao mot ket qua. */
    public CccdOcrResult ocr(MultipartFile frontImage, MultipartFile backImage) {
        CccdOcrResult front = ocr(frontImage, "front");
        CccdOcrResult back = ocr(backImage, "back");

        if (front.citizenId() == null || front.citizenId().isBlank()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Khong doc duoc so CCCD tu mat truoc — vui long chup lai anh ro hon");
        }
        if (back.issueDate() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Khong doc duoc ngay cap tu mat sau — vui long chup ro mat sau CCCD");
        }

        return new CccdOcrResult(
                uuTien(front.citizenId(), back.citizenId()),
                uuTien(front.fullName(), back.fullName()),
                uuTien(front.dateOfBirth(), back.dateOfBirth()),
                uuTien(front.gender(), back.gender()),
                uuTien(front.nationality(), back.nationality()),
                uuTien(front.hometown(), back.hometown()),
                uuTien(front.address(), back.address()),
                uuTien(back.issueDate(), front.issueDate()),
                uuTien(back.expiryDate(), front.expiryDate())
        );
    }

    /** OCR mot mat, voi side de bo tro xu ly ngay tren mat sau. */
    private CccdOcrResult ocr(MultipartFile image, String side) {

        validateImageFormat(image);

        byte[] imageBytes;
        String originalFilename;
        String contentType;
        try {
            imageBytes = image.getBytes();
            // Do not put a caller-controlled filename into multipart headers.
            originalFilename = "cccd.jpg";
            contentType = image.getContentType() != null
                    ? image.getContentType() : "image/jpeg";
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Khong doc duoc file anh: " + e.getMessage());
        }

        // Xay dung multipart body dang byte[] de giu nguyen du lieu binary (anh)
        String boundary = "CccdOcrBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartBytes(boundary, originalFilename, contentType, imageBytes, side);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(aiServiceUrl))
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                .build();

        log.debug("Gui anh CCCD den AI Service OCR, kich thuoc={} bytes", imageBytes.length);

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Yeu cau OCR bi gian doan, thu lai sau");
        } catch (IOException e) {
            log.warn("Khong ket noi duoc AI Service: {}", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Khong ket noi duoc AI Service, thu lai sau");
        }

        return parseResponse(response);
    }

    // -------------------------------------------------------------------------
    // Noi bo
    // -------------------------------------------------------------------------

    private void validateImageFormat(MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Anh CCCD khong duoc de trong");
        }
        String ct = image.getContentType();
        if (ct == null || (!ct.startsWith("image/jpeg") && !ct.startsWith("image/png")
                && !ct.startsWith("image/webp"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Chi chap nhan anh dinh dang JPG, PNG hoac WebP");
        }
        if (image.getSize() > 5L * 1024 * 1024) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Anh CCCD khong duoc lon hon 5 MB");
        }
    }

    /**
     * Xay dung multipart/form-data dang byte[] de dam bao du lieu binary nguyen ven.
     * Dung RFC 2046 boundary, gom part "side" va part "image".
     */
    private static byte[] buildMultipartBytes(
            String boundary, String filename, String contentType, byte[] imageBytes, String side) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();

            String sidePart = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"side\"\r\n"
                    + "\r\n" + side + "\r\n";
            out.write(sidePart.getBytes(StandardCharsets.UTF_8));

            // -- boundary\r\n
            String header = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"image\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: " + contentType + "\r\n"
                    + "\r\n";
            out.write(header.getBytes(StandardCharsets.UTF_8));

            // Du lieu anh (binary)
            out.write(imageBytes);

            // \r\n-- boundary --\r\n
            String footer = "\r\n--" + boundary + "--\r\n";
            out.write(footer.getBytes(StandardCharsets.UTF_8));

            return out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Loi xay dung multipart body", e);
        }
    }

    private static <T> T uuTien(T primary, T fallback) {
        return primary != null ? primary : fallback;
    }

    private CccdOcrResult parseResponse(HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            log.warn("AI Service tra ma HTTP {}", response.statusCode());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Dich vu AI Service tra loi " + response.statusCode() + " — thu lai sau");
        }

        try {
            JsonNode root = objectMapper.readTree(response.body());

            // AI Service: errorCode = 0 la thanh cong
            int errorCode = root.path("errorCode").asInt(-1);
            if (errorCode != 0) {
                log.warn("AI Service OCR that bai: errorCode={}", errorCode);
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Khong doc duoc thong tin CCCD. Vui long chup ro hai mat CCCD va thu lai.");
            }

            // data la mang JSON, lay phan tu dau tien
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "AI Service khong tra ve du lieu CCCD — kiem tra lai anh co ro khong");
            }
            JsonNode item = data.get(0);

            return new CccdOcrResult(
                    text(item, "id"),
                    text(item, "name"),
                    parseDate(text(item, "dob")),
                    mapGender(text(item, "sex")),
                    text(item, "nationality"),
                    text(item, "hometown"),
                    text(item, "address"),
                    parseDate(text(item, "issue_date")),
                    parseDate(text(item, "doe"))
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Loi parse response AI Service", e);
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Phan tich ket qua AI Service that bai — thu lai hoac lien he ho tro");
        }
    }

    /** Lay text tu JsonNode, tra null neu missing/null/rong. */
    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        String s = v.asText("").trim();
        return s.isEmpty() || "N/A".equalsIgnoreCase(s) ? null : s;
    }

    /**
     * Parse ngay dang dd/MM/yyyy.
     * Tra null neu chuoi null/rong/sai dinh dang thay vi nem exception.
     */
    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim(), CCCD_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Chuan hoa gioi tinh tu OCR ("Nam"/"Nu"/"Nữ") sang MALE/FEMALE. */
    private static String mapGender(String raw) {
        if (raw == null) return null;
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        return switch (normalized) {
            case "NAM", "MALE", "M" -> "MALE";
            case "NỮ", "NU", "FEMALE", "F" -> "FEMALE";
            default -> raw.trim(); // Giu nguyen neu khong nhan ra
        };
    }
}
