package vn.edu.srp.residence.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.exception.ApiException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

@RestController
@RequestMapping("/files")
public class FileController {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_VIDEO_BYTES = 50L * 1024 * 1024;

    private final Path uploadDir;

    public FileController(@Value("${app.upload.dir:uploads}") String uploadDirStr) {
        // Luu vao thu muc backend/backend/residence-service/uploads (tuong doi voi thu muc chay)
        this.uploadDir = Paths.get(uploadDirStr).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.uploadDir);
        } catch (IOException e) {
            throw new RuntimeException("Could not create upload directory!", e);
        }
    }

    @PostMapping("/upload")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> uploadFile(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File is empty");
        }
        String originalFilename = StringUtils.cleanPath(file.getOriginalFilename() != null ? file.getOriginalFilename() : "");
        int dot = originalFilename.lastIndexOf('.');
        String ext = dot > 0 ? originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        Kind kind = KINDS.get(ext);
        if (kind == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Chi chap nhan anh (jpg, png, webp, heic) hoac video (mp4, webm, mov)");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT).split(";")[0].trim();
        if (!kind.contentTypes().contains(contentType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Duoi file khong khop loai noi dung");
        }
        if (file.getSize() > (kind.video() ? MAX_VIDEO_BYTES : MAX_IMAGE_BYTES)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, kind.video() ? "Video toi da 50MB" : "Anh toi da 10MB");
        }

        String newFilename = UUID.randomUUID() + "." + ext;
        try {
            byte[] head = new byte[12];
            int n;
            try (var in = file.getInputStream()) { n = in.readNBytes(head, 0, head.length); }
            if (!kind.magic().test(java.util.Arrays.copyOf(head, n))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Noi dung file khong dung dinh dang");
            }
            Path targetLocation = this.uploadDir.resolve(newFilename);
            Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);

            // Tra ve duong dan tuong doi qua Gateway
            return Map.of("url", "/api/v1/residence/files/" + newFilename);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store file. Please try again!");
        }
    }

    private record Kind(boolean video, Set<String> contentTypes, Predicate<byte[]> magic) {}

    private static boolean startsWith(byte[] b, int... sig) {
        if (b.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }

    private static boolean ftyp(byte[] b) { return b.length >= 8 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p'; }

    private static final Kind JPEG = new Kind(false, Set.of("image/jpeg", "image/jpg"), b -> startsWith(b, 0xFF, 0xD8, 0xFF));
    private static final Kind HEIC = new Kind(false, Set.of("image/heic", "image/heif"), FileController::ftyp);
    private static final Map<String, Kind> KINDS = Map.of(
            "jpg", JPEG, "jpeg", JPEG,
            "png", new Kind(false, Set.of("image/png"), b -> startsWith(b, 0x89, 0x50, 0x4E, 0x47)),
            "webp", new Kind(false, Set.of("image/webp"), b -> startsWith(b, 'R', 'I', 'F', 'F')
                    && b.length >= 12 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P'),
            "heic", HEIC, "heif", HEIC,
            "mp4", new Kind(true, Set.of("video/mp4"), FileController::ftyp),
            "mov", new Kind(true, Set.of("video/quicktime"), FileController::ftyp),
            "webm", new Kind(true, Set.of("video/webm"), b -> startsWith(b, 0x1A, 0x45, 0xDF, 0xA3)));
}
