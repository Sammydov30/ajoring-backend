package com.ajoring.api.shared.web;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Minimal RFC 4180 CSV writer: fields are quoted only when they contain a
 * comma, quote or newline, embedded quotes are doubled, and rows end with CRLF.
 * No external dependency - CSV export for the admin reports is this small.
 */
public final class Csv {

    private Csv() {
    }

    /** Renders a header row followed by data rows into a single CSV document. */
    public static String of(List<String> header, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(row(header));
        for (List<String> r : rows) {
            sb.append(row(r));
        }
        return sb.toString();
    }

    private static String row(List<String> cells) {
        return cells.stream().map(Csv::escape).collect(Collectors.joining(",")) + "\r\n";
    }

    /** Escapes one field; null becomes an empty cell. */
    public static String escape(Object value) {
        if (value == null) {
            return "";
        }
        String s = value.toString();
        boolean needsQuote = s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r");
        if (needsQuote) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
