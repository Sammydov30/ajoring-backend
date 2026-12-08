package com.ajoring.api.payments;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Parses a raw webhook body into a JsonNode. A malformed body is a 422, not a 500. */
final class Json {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {
    }

    static JsonNode parse(String body) {
        try {
            return MAPPER.readTree(body);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Malformed webhook body");
        }
    }
}
