package vn.edu.srp.billing.config;

import org.springframework.context.annotation.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class HttpClientConfig {

    /**
     * Han doc phan hoi cua MoMo. {@code RestClient.create()} tran KHONG co han nao: mot ket noi
     * mo ma khong bao gio tra loi se treo dung luong xu ly do MAI MAI. Voi pool mac dinh 10
     * connection cua Hikari va cac duong cham MoMo, day la duong ngan nhat de ca billing-service
     * dung lai vi mot su co ben ngoai.
     *
     * <p>15 giay: dai hon nhieu so voi thoi gian dap ung binh thuong cua {@code /create} va
     * {@code /query} (duoi mot giay tren sandbox), nhung van du ngan de mot request treo nha ra
     * trong vong doi cua mot lan bam nut. Timeout o day di ra thanh RuntimeException, va ca hai
     * duong goi MoMo deu da co nhanh xu ly cho no: {@code startMoMo} nhip 2 go hoa don khoi
     * PROCESSING roi tra 502, {@code tryQueryStatus} nuot va di tiep.
     */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    /** Bat tay TCP + TLS voi MoMo. Ngan hon HAN_DOC: khong noi duoc thi biet ngay. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    RestClient restClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        return RestClient.builder().requestFactory(factory).build();
    }
}
