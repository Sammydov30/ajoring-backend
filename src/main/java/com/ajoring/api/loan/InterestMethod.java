package com.ajoring.api.loan;

/**
 * How interest is computed. {@code FLAT} charges simple interest on the original
 * principal for the full term — {@code principal × rate × termMonths / 12} — spread
 * evenly across installments. It is the common microfinance convention and keeps
 * the schedule predictable. More methods (reducing-balance, etc.) can be added here.
 */
public enum InterestMethod {
    FLAT
}
