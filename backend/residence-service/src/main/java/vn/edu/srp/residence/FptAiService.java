package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/**
 * Giao tiep voi FPT.AI Vision API de OCR anh CCCD.
 *
 * <p>Bao mat:
 * <ul>
 *   <li>API key lay tu bien moi truong {@code FPT_AI_API_KEY}, KHONG BAO GIO duoc log.</li>
 *   <li>Anh CCCD khong duoc luu lai sau khi OCR xong.</li>
 *   <li>Dich vu nay chi chay phia Backend — Frontend tuyet doi khong biet API key.</li>
 * </ul>
 *
 * <p>Endpoint FPT.AI: {@code POST https://api.fpt.ai/vision/idr/vnm}
 * Header: {@code api-key: <key>}
 * Body: multipart/form-data, field "image"
 */
@Service
public class FptAiService {

    private static final Logger log = LoggerFactory.getLogger(FptAiService.class);

    private static final String FPT_AI_URL = "https://api.fpt.ai/vision/idr/vnm";

    /** Dinh dang ngay FPT.AI tra ve: dd/MM/yyyy */
    private static final DateTimeFormatter FPT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final String apiKey;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public FptAiService(
            @Value("${fpt.ai.api-key:}") String apiKey,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newHttpClient();
    }

    /**
     * Gui anh CCCD den FPT.AI va tra ve ket qua OCR.
     *
     * @param image Anh CCCD tu Frontend (jpg/png/webp, toi da 5 MB)
     * @return Thong tin CCCD doc duoc
     * @throws ApiException neu API key chua cau hinh, FPT.AI loi, hoac khong doc duoc
     */
    public CccdOcrResult ocr(MultipartFile image) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "FPT.AI API key chua duoc cau hinh — lien he quan tri vien");
        }

        validateImageFormat(image);

        byte[] imageBytes;
        String originalFilename;
        String contentType;
        try {
            imageBytes = image.getBytes();
            originalFilename = image.getOriginalFilename() != null
                    ? image.getOriginalFilename() : "cccd.jpg";
            contentType = image.getContentType() != null
                    ? image.getContentType() : "image/jpeg";
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Khong doc duoc file anh: " + e.getMessage());
        }

        // Xay dung multipart body dang byte[] de giu nguyen du lieu binary (anh)
        String boundary = "FptAiBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartBytes(boundary, originalFilename, contentType, imageBytes);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(FPT_AI_URL))
                .header("api-key", apiKey)   // TUYET DOI KHONG LOG dong nay
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                .build();

        log.debug("Gui anh CCCD den FPT.AI OCR, kich thuoc={} bytes", imageBytes.length);

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Khong ket noi duoc FPT.AI", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Khong ket noi duoc dich vu nhan dien CCCD, thu lai sau");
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
     * Dung RFC 2046 boundary, chi co mot part "image".
     */
    private static byte[] buildMultipartBytes(
            String boundary, String filename, String contentType, byte[] imageBytes) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();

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

    private CccdOcrResult parseResponse(HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            log.warn("FPT.AI tra ma HTTP {}", response.statusCode());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Dich vu FPT.AI tra loi " + response.statusCode() + " — thu lai sau");
        }

        try {
            JsonNode root = objectMapper.readTree(response.body());

            // FPT.AI: errorCode = 0 la thanh cong
            int errorCode = root.path("errorCode").asInt(-1);
            if (errorCode != 0) {
                String msg = root.path("errorMessage").asText("Khong doc duoc CCCD");
                log.warn("FPT.AI OCR that bai: errorCode={}, message={}", errorCode, msg);
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Khong doc duoc thong tin CCCD: " + msg
                        + ". Vui long chup ro ngan truoc mat CCCD va thu lai.");
            }

            // data la mang JSON, lay phan tu dau tien
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "FPT.AI khong tra ve du lieu CCCD — kiem tra lai anh co ro khong");
            }
            JsonNode item = data.get(0);

            return new CccdOcrResult(
                    text(item, "id"),
                    text(item, "name"),
                    parseDate(text(item, "dob")),
                    mapGender(text(item, "sex")),
                    text(item, "nationality"),
                    text(item, "address"),
                    parseDate(text(item, "issue_date")),
                    parseDate(text(item, "doe"))
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Loi parse response FPT.AI", e);
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Phan tich ket qua FPT.AI that bai — thu lai hoac lien he ho tro");
        }
    }

    /** Lay text tu JsonNode, tra null neu missing/null/rong. */
    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        String s = v.asText("").trim();
        return s.isEmpty() ? null : s;
    }

    /**
     * Parse ngay dang dd/MM/yyyy (dinh dang FPT.AI tra ve).
     * Tra null neu chuoi null/rong/sai dinh dang thay vi nem exception.
     */
    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim(), FPT_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Chuan hoa gioi tinh tu FPT.AI ("Nam"/"Nu"/"Nam"/"Nữ") sang MALE/FEMALE. */
    private static String mapGender(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase()) {
            case "nam", "male", "m" -> "MALE";
            case "nữ", "nu", "female", "f" -> "FEMALE";
            default -> raw; // Giu nguyen neu khong nhan ra
        };
    }
}
