package com.ajoring.api.shared.error;

import com.ajoring.api.shared.web.RequestIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes the standard RFC 9457 error body directly to the servlet response.
 * Used by the security entry point and access-denied handler, which run before
 * the {@code @RestControllerAdvice} and so cannot rely on it. One shape, one place.
 */
@Component
public class ApiErrorWriter {

    private static final String TYPE_PREFIX = "https://ajoring.example/errors/";

    private final ObjectMapper objectMapper;

    public ApiErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, ErrorCode code, String detail) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", URI.create(TYPE_PREFIX + code.name().toLowerCase().replace('_', '-')).toString());
        body.put("title", code.status().getReasonPhrase());
        body.put("status", code.status().value());
        body.put("detail", detail);
        body.put("code", code.name());
        body.put("requestId", MDC.get(RequestIdFilter.MDC_KEY));

        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
