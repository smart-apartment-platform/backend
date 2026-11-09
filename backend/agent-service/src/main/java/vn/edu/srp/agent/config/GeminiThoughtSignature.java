package vn.edu.srp.agent.config;

import java.io.IOException;
import java.net.URI;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.reactivestreams.Publisher;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.reactive.ClientHttpRequest;
import org.springframework.http.client.reactive.ClientHttpRequestDecorator;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Gemini 3 bat buoc moi functionCall trong lich su gui lai kem thought_signature (400 "Function call is missing
 * a thought_signature"). API tuong thich OpenAI tra chu ky o tool_calls[].extra_content.google nhung Spring AI
 * bo truong nay khi doc phan hoi, nen vong tool thu hai luon hong. O day gan chu ky gia ma Google cho phep
 * ("skip_thought_signature_validator") vao tin assistant co tool_calls truoc khi gui — ap cho ca call()
 * (RestClient) lan stream() (WebClient). Chi dong vao request chat/completions toi Gemini; Grok, gateway,
 * embedding giu nguyen.
 */
@Configuration
public class GeminiThoughtSignature {

    static final String GEMINI_HOST = "generativelanguage.googleapis.com";
    static final String CHU_KY_GIA = "skip_thought_signature_validator";

    private final ObjectMapper json;

    public GeminiThoughtSignature(ObjectMapper json) {
        this.json = json;
    }

    static boolean apDung(URI uri) {
        return GEMINI_HOST.equals(uri.getHost()) && uri.getPath().endsWith("/chat/completions");
    }

    /** Body da them chu ky; tra nguyen mang cu neu khong co tool_calls nao thieu chu ky (hoac khong phai JSON). */
    byte[] ganChuKy(byte[] body) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (IOException e) {
            return body;
        }
        boolean doi = false;
        for (JsonNode m : root.path("messages")) {
            for (JsonNode c : m.path("tool_calls")) {
                if (c instanceof ObjectNode call && !call.has("extra_content")) {
                    call.putObject("extra_content").putObject("google").put("thought_signature", CHU_KY_GIA);
                    doi = true;
                }
            }
        }
        if (!doi) return body;
        try {
            return json.writeValueAsBytes(root);
        } catch (IOException e) {
            return body;
        }
    }

    @Bean
    RestClientCustomizer geminiThoughtSignatureRest() {
        ClientHttpRequestInterceptor gan = (req, body, exec) ->
                exec.execute(req, apDung(req.getURI()) ? ganChuKy(body) : body);
        return b -> b.requestInterceptor(gan);
    }

    @Bean
    WebClientCustomizer geminiThoughtSignatureWeb() {
        ExchangeFilterFunction gan = (req, next) -> next.exchange(apDung(req.url()) ? boc(req) : req);
        return b -> b.filter(gan);
    }

    /** Body cua WebClient la BodyInserter: chen decorator gom het buffer, sua roi moi ghi ra. */
    private ClientRequest boc(ClientRequest req) {
        BodyInserter<?, ? super ClientHttpRequest> goc = req.body();
        return ClientRequest.from(req).body((out, ctx) -> goc.insert(new ClientHttpRequestDecorator(out) {
            @Override
            public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                return DataBufferUtils.join(Flux.from(body)).flatMap(buf -> {
                    byte[] cu = new byte[buf.readableByteCount()];
                    buf.read(cu);
                    DataBufferUtils.release(buf);
                    byte[] moi = ganChuKy(cu);
                    getHeaders().setContentLength(moi.length);
                    return super.writeWith(Mono.just(bufferFactory().wrap(moi)));
                });
            }
        }, ctx)).build();
    }
}
