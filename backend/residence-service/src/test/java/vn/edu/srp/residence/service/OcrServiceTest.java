package vn.edu.srp.residence.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.residence.exception.ApiException;

class OcrServiceTest {
    final HttpClient http = mock(HttpClient.class);
    final OcrService service = new OcrService("http://ai.test/ocr", new ObjectMapper(), http);
    final MockMultipartFile image = new MockMultipartFile("image", "cccd.jpg", "image/jpeg", new byte[]{1, 2});

    @Test
    void ioFailureDoesNotInterruptRequestThread() throws Exception {
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenThrow(new IOException("offline"));
        assertThatThrownBy(() -> service.ocr(image)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
    }

    @Test
    void interruptedCallPreservesInterruptFlag() throws Exception {
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenThrow(new InterruptedException());
        try {
            assertThatThrownBy(() -> service.ocr(image)).isInstanceOf(ApiException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void usesBoundedWaitAndStrictDates() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
            {"errorCode":0,"data":[{"id":"012345678901","dob":"31/02/2000","issue_date":"29/02/2020","nationality":"N/A"}]}
            """);
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenAnswer(call -> {
            HttpRequest request = call.getArgument(0);
            assertThat(request.timeout()).contains(Duration.ofSeconds(25));
            return response;
        });
        var result = service.ocr(image);
        assertThat(result.dateOfBirth()).isNull();
        assertThat(result.issueDate()).hasToString("2020-02-29");
        assertThat(result.nationality()).isNull();
    }
}
