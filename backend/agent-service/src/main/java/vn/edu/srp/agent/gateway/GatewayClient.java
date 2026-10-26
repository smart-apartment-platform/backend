package vn.edu.srp.agent.gateway;

import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.web.RequestUser;

/** Goi lai gateway bang CHINH token cua nguoi chat — AI khong bao gio co quyen hon nguoi dung. */
@Component
public class GatewayClient {

    private final RestClient rest;
    private final ObjectMapper json;

    public GatewayClient(RestClient.Builder builder, AgentProperties props, ObjectMapper json) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = builder.baseUrl(props.gatewayUrl()).requestFactory(factory).build();
        this.json = json;
    }

    public JsonNode get(RequestUser u, String pathAndQuery) {
        return send(u, HttpMethod.GET, pathAndQuery, null);
    }

    public JsonNode send(RequestUser u, HttpMethod method, String path, Object body) {
        try {
            var spec = rest.method(method).uri(path).header("Authorization", u.bearer())
                    .accept(MediaType.APPLICATION_JSON);
            if (body != null) spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            String raw = spec.retrieve().body(String.class);
            return raw == null || raw.isBlank() ? json.createObjectNode() : json.readTree(raw);
        } catch (RestClientResponseException e) {
            throw new GatewayCallException(e.getStatusCode().value(), detail(e.getResponseBodyAsString()));
        } catch (GatewayCallException e) {
            throw e;
        } catch (Exception e) {
            throw new GatewayCallException(503, "Không gọi được hệ thống: " + e.getClass().getSimpleName());
        }
    }

    private String detail(String body) {
        try {
            JsonNode n = json.readTree(body);
            return n.path("detail").asText(body);
        } catch (Exception e) {
            return body;
        }
    }
}
