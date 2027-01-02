package org.myweb.flowmat.mes.identity.flowmat;

import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uses FlowMat's public HTTP API as the caller: the caller's token goes with every request, so FlowMat applies its own access
 * rules. FlowMat's 401, 403 and 404 come back as the same refusals; anything else it answers, or no answer, is a 502.
 */
@Slf4j
@Component
public class FlowMatClient {
    private final RestClient rest;
    private final JsonMapper mapper;

    public FlowMatClient(RestClient.Builder builder, JsonMapper mapper,
                         @Value("${flowmat.api.base-url}") String baseUrl,
                         @Value("${flowmat.api.connect-timeout:2s}") Duration connectTimeout,
                         @Value("${flowmat.api.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.rest = builder.baseUrl(baseUrl).requestFactory(factory).build();
        this.mapper = mapper;
    }

    /** The {@code data} of FlowMat's answer to a GET, as the caller. */
    public JsonNode get(String uriTemplate, Object... variables) {
        return ask("GET " + uriTemplate, rest.get().uri(uriTemplate, variables));
    }

    /**
     * A POST as the caller. Besides the refusals of a GET, FlowMat's 400 and 409 come back as a 409 with what it says. A 502 leaves open
     * whether it was carried out, so send only what may be sent again.
     */
    public JsonNode post(String uriTemplate, Object body, Object... variables) {
        return ask("POST " + uriTemplate, rest.post().uri(uriTemplate, variables).contentType(MediaType.APPLICATION_JSON).body(mapper.writeValueAsString(body)));
    }

    private JsonNode ask(String what, RestClient.RequestHeadersSpec<?> request) {
        String token = CallerToken.current().orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        String body;
        try {
            body = request.header(HttpHeaders.AUTHORIZATION, token).accept(MediaType.APPLICATION_JSON).retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            throw refusal(e, what);
        } catch (ResourceAccessException e) {
            log.warn("FlowMat did not answer {}: {}", what, e.getMessage());
            throw new BusinessException(ErrorCode.BAD_GATEWAY);
        }
        try {
            JsonNode data = body == null ? null : mapper.readTree(body).path("data");
            if (data == null || data.isMissingNode()) {
                throw new BusinessException(ErrorCode.BAD_GATEWAY);
            }
            return data;
        } catch (JacksonException e) {
            log.warn("FlowMat answered {} with something other than its envelope", what);
            throw new BusinessException(ErrorCode.BAD_GATEWAY);
        }
    }

    private BusinessException refusal(RestClientResponseException e, String what) {
        String message = message(e);
        int status = e.getStatusCode().value();
        if (what.startsWith("POST") && (status == 400 || status == 409)) {
            return new BusinessException(ErrorCode.CONFLICT, message);
        }
        return switch (status) {
            case 401 -> new BusinessException(ErrorCode.UNAUTHORIZED, message);
            case 403 -> new BusinessException(ErrorCode.FORBIDDEN, message);
            case 404 -> new BusinessException(ErrorCode.NOT_FOUND, message);
            default -> {
                log.warn("FlowMat answered {} with {}", what, status);
                yield new BusinessException(ErrorCode.BAD_GATEWAY);
            }
        };
    }

    private String message(RestClientResponseException e) {
        try {
            JsonNode message = mapper.readTree(e.getResponseBodyAsString()).path("message");
            return message.isString() && !message.asString().isBlank() ? message.asString() : null;
        } catch (JacksonException ignored) {
            return null;
        }
    }
}
