package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.residence.exception.ApiExceptionHandler;

import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerTest {

    @TempDir Path dir;

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
    private static final byte[] MP4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
    private static final byte[] WEBM = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0, 0, 0};

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new FileController(dir.toString()))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    private static byte[] pad(byte[] head, int size) {
        byte[] b = new byte[size];
        System.arraycopy(head, 0, b, 0, Math.min(head.length, size));
        return b;
    }

    private org.springframework.test.web.servlet.ResultActions up(String name, String type, byte[] body) throws Exception {
        return mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", name, type, body)));
    }

    @Test
    void nhanCacDinhDangHopLe() throws Exception {
        up("clip.mp4", "video/mp4", MP4).andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.endsWith(".mp4")));
        up("a.JPG", "image/jpeg", JPEG).andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.endsWith(".jpg")));
        up("a.png", "image/png", PNG).andExpect(status().isCreated());
        up("a.webp", "image/webp", WEBP).andExpect(status().isCreated());
        up("v.webm", "video/webm", WEBM).andExpect(status().isCreated());
        up("v.mov", "video/quicktime", MP4).andExpect(status().isCreated());
        up("a.heic", "image/heic", MP4).andExpect(status().isCreated());
    }

    @Test
    void tuChoiPdf() throws Exception {
        up("a.pdf", "application/pdf", new byte[]{1}).andExpect(status().isBadRequest());
    }

    @Test
    void tuChoiDuoiNgoaiWhitelistDuKhaiLaAnh() throws Exception {
        up("evil.html", "image/png", PNG).andExpect(status().isBadRequest());
        up("evil.svg", "image/svg+xml", PNG).andExpect(status().isBadRequest());
        up("noext", "image/png", PNG).andExpect(status().isBadRequest());
    }

    @Test
    void tuChoiDuoiKhongKhopContentType() throws Exception {
        up("a.png", "video/mp4", PNG).andExpect(status().isBadRequest());
        up("a.mp4", "image/png", MP4).andExpect(status().isBadRequest());
    }

    @Test
    void tuChoiNoiDungKhongDungMagicBytes() throws Exception {
        up("a.png", "image/png", "<html>x</html>".getBytes()).andExpect(status().isBadRequest());
        up("a.mp4", "video/mp4", JPEG).andExpect(status().isBadRequest());
    }

    @Test
    void gioiHanKichThuocTheoLoaiThat() throws Exception {
        // anh >10MB bi chan, ke ca khi khai Content-Type la video hay dat duoi la video
        up("a.png", "image/png", pad(PNG, 10 * 1024 * 1024 + 1)).andExpect(status().isBadRequest());
        up("a.png", "video/mp4", pad(PNG, 10 * 1024 * 1024 + 1)).andExpect(status().isBadRequest());
        up("v.webm", "video/webm", pad(WEBM, 10 * 1024 * 1024 + 1)).andExpect(status().isCreated());
        up("v.webm", "video/webm", pad(WEBM, 50 * 1024 * 1024 + 1)).andExpect(status().isBadRequest());
    }
}
