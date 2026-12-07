package com.ajoring.api.account;

import org.springframework.stereotype.Component;

/**
 * Generates 10-digit NUBAN account numbers (a 9-digit serial + 1 check digit),
 * using the Central Bank of Nigeria check-digit algorithm over the institution
 * code and the serial. The institution code comes from configuration.
 */
@Component
public class NubanGenerator {

    // CBN weights applied to the 12 digits (6-digit bank code + 9-digit serial
    // uses 15; the published 3-7-3 pattern over the 12 significant digits here).
    private static final int[] WEIGHTS = {3, 7, 3, 3, 7, 3, 3, 7, 3, 3, 7, 3};

    private final BankProperties properties;

    public NubanGenerator(BankProperties properties) {
        this.properties = properties;
    }

    /** Build the 10-digit account number for a given serial. */
    public String forSerial(long serial) {
        String serial9 = String.format("%09d", serial % 1_000_000_000L);
        String bank3 = normalizeBankCode(properties.institutionCode());
        int check = checkDigit(bank3 + serial9);
        return serial9 + check;
    }

    /**
     * CBN NUBAN check digit: weighted sum of the 12 digits (3-digit bank code +
     * 9-digit serial) mod 10, subtracted from 10; a result of 10 becomes 0.
     */
    static int checkDigit(String twelveDigits) {
        int sum = 0;
        for (int i = 0; i < WEIGHTS.length; i++) {
            sum += (twelveDigits.charAt(i) - '0') * WEIGHTS[i];
        }
        int mod = sum % 10;
        int check = 10 - mod;
        return check == 10 ? 0 : check;
    }

    private static String normalizeBankCode(String code) {
        String digits = code == null ? "" : code.replaceAll("\\D", "");
        if (digits.length() >= 3) {
            return digits.substring(0, 3);
        }
        return String.format("%03d", digits.isEmpty() ? 0 : Integer.parseInt(digits));
    }
}
