package vn.edu.srp.residence.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.residence.ApiExceptionHandler;

import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerTest {

    @TempDir Path dir;

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new FileController(dir.toString()))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void nhanVideoMp4() throws Exception {
        mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", "clip.mp4", "video/mp4", new byte[]{1, 2, 3})))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.endsWith(".mp4")));
    }

    @Test
    void nhanAnh() throws Exception {
        mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1})))
                .andExpect(status().isCreated());
    }

    @Test
    void tuChoiPdf() throws Exception {
        mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1})))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tuChoiAnhTren10MbNhungChoVideoLon() throws Exception {
        byte[] lon = new byte[10 * 1024 * 1024 + 1];
        mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", "a.png", "image/png", lon)))
                .andExpect(status().isBadRequest());
        mvc().perform(multipart("/files/upload").file(new MockMultipartFile("file", "v.webm", "video/webm", lon)))
                .andExpect(status().isCreated());
    }
}
