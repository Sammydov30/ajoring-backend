package com.ajoring.api.settings;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;

import java.math.BigDecimal;
import java.util.Set;

/**
 * The value kinds a setting can hold. Each knows how to validate a raw string,
 * so the admin can never store a value the code will later fail to parse.
 */
public enum SettingType {
    STRING {
        @Override
        void validate(String value, Set<String> allowed) {
            if (!allowed.isEmpty() && !allowed.contains(value)) {
                throw invalid("one of " + allowed, value);
            }
        }
    },
    BOOLEAN {
        @Override
        void validate(String value, Set<String> allowed) {
            if (!"true".equals(value) && !"false".equals(value)) {
                throw invalid("true or false", value);
            }
        }
    },
    INTEGER {
        @Override
        void validate(String value, Set<String> allowed) {
            try {
                Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw invalid("a whole number", value);
            }
        }
    },
    DECIMAL {
        @Override
        void validate(String value, Set<String> allowed) {
            try {
                if (new BigDecimal(value).signum() < 0) {
                    throw invalid("a non-negative number", value);
                }
            } catch (NumberFormatException e) {
                throw invalid("a number", value);
            }
        }
    };

    abstract void validate(String value, Set<String> allowed);

    static BusinessException invalid(String expected, String value) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, "Expected " + expected + ", got '" + value + "'");
    }
}
