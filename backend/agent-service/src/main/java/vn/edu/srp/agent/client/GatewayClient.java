package vn.edu.srp.agent.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.exception.GatewayCallException;

/** Goi lai gateway bang CHINH token cua nguoi chat — AI khong bao gio co quyen hon nguoi dung. */
@Component
public class GatewayClient {

    private static final Logger log = LoggerFactory.getLogger(GatewayClient.class);

    private final RestClient rest;
    private final ObjectMapper json;

    public GatewayClient(RestClient.Builder builder, AgentProperties props, ObjectMapper json) {
        // JDK HttpClient, KHONG dung SimpleClientHttpRequestFactory: HttpURLConnection khong ho tro PATCH
        // ("Invalid HTTP method: PATCH") → moi the PATCH (huy khach, sua hoa don, phan cong...) loi khi xac nhan.
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = builder.baseUrl(props.gatewayUrl()).requestFactory(factory).build();
        this.json = json;
    }

    public JsonNode get(RequestUser u, String pathAndQuery) {
        return send(u, HttpMethod.GET, pathAndQuery, null);
    }

    public JsonNode get(RequestUser u, URI uri) {
        return send(u, HttpMethod.GET, uri, null);
    }

    /** Dung URI da ma hoa san (khong bi RestClient ma hoa lai); gia tri null/rong bi bo qua. */
    public static URI uri(String path, String... nameValue) {
        var b = UriComponentsBuilder.fromPath(path);
        var vars = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < nameValue.length; i += 2) {
            if (nameValue[i + 1] == null) continue;
            b.queryParam(nameValue[i], "{" + nameValue[i] + "}");
            vars.put(nameValue[i], nameValue[i + 1]);
        }
        return b.encode().buildAndExpand(vars).toUri();
    }

    public JsonNode send(RequestUser u, HttpMethod method, String path, Object body) {
        return exec(u, method, rest.method(method).uri(path), body, null);
    }

    /**
     * Ban co Idempotency-Key: ActionService dung id the lam khoa, bam Xac nhan hai lan (hoac retry)
     * khong ghi hai lan o dich vu co kiem khoa (vd billing ghi nhan thanh toan). Dich vu khac bo qua header.
     */
    public JsonNode send(RequestUser u, HttpMethod method, String path, Object body, String idempotencyKey) {
        return exec(u, method, rest.method(method).uri(path), body, idempotencyKey);
    }

    public JsonNode send(RequestUser u, HttpMethod method, URI uri, Object body) {
        return exec(u, method, rest.method(method).uri(uri), body, null);
    }

    private JsonNode exec(RequestUser u, HttpMethod method, RestClient.RequestBodySpec base, Object body,
                          String idempotencyKey) {
        try {
            var spec = base.header("Authorization", u.bearer())
                    .accept(MediaType.APPLICATION_JSON);
            if (idempotencyKey != null) spec = spec.header("Idempotency-Key", idempotencyKey);
            if (body != null) spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            String raw = spec.retrieve().body(String.class);
            return raw == null || raw.isBlank() ? json.createObjectNode() : json.readTree(raw);
        } catch (RestClientResponseException e) {
            throw new GatewayCallException(e.getStatusCode().value(), detail(e.getResponseBodyAsString()));
        } catch (GatewayCallException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Goi gateway loi: {}", e.toString());
            throw new GatewayCallException(503, "Không gọi được hệ thống.");
        }
    }

    /** Chi lay truong detail cua ProblemDetail; body khac (HTML 502, JSON loi mac dinh) → null, khong chuyen tiep. */
    private String detail(String body) {
        try {
            JsonNode d = json.readTree(body).path("detail");
            return d.isTextual() && !d.asText().isBlank() ? d.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
