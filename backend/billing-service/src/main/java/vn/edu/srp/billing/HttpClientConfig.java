package vn.edu.srp.billing;

import org.springframework.context.annotation.*;
import org.springframework.web.client.RestClient;

@Configuration
public class HttpClientConfig {
    @Bean
    RestClient restClient() {
        return RestClient.create();
    }
}
