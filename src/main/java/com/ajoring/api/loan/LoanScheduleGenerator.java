package com.ajoring.api.loan;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a flat-rate repayment schedule. Interest for the whole term is
 * {@code principal × rate% × termMonths / 12}, and both principal and interest
 * are split evenly across the installments. Every figure is rounded to kobo, and
 * the final installment absorbs the rounding remainder so the installments sum
 * back <em>exactly</em> to the principal and the total interest — no money is lost
 * or invented by rounding.
 */
@Component
public class LoanScheduleGenerator {

    private static final BigDecimal MONTHS_PER_YEAR_TIMES_HUNDRED = new BigDecimal("1200");

    /** One row of the schedule, before it is tied to a persisted loan. */
    public record Installment(int installmentNo, LocalDate dueDate, BigDecimal principalDue, BigDecimal interestDue) {
    }

    /** The flat interest charged over the whole term, rounded to kobo. */
    public BigDecimal totalInterest(BigDecimal principal, BigDecimal annualRatePercent, int termMonths) {
        return principal
                .multiply(annualRatePercent)
                .multiply(BigDecimal.valueOf(termMonths))
                .divide(MONTHS_PER_YEAR_TIMES_HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /**
     * Generate the schedule. {@code firstDueDate} is when installment 1 falls due;
     * each later installment is one month after the previous.
     */
    public List<Installment> generate(BigDecimal principal, BigDecimal annualRatePercent,
                                      int termMonths, LocalDate firstDueDate) {
        BigDecimal totalInterest = totalInterest(principal, annualRatePercent, termMonths);

        BigDecimal principalPer = principal.divide(BigDecimal.valueOf(termMonths), 2, RoundingMode.DOWN);
        BigDecimal interestPer = totalInterest.divide(BigDecimal.valueOf(termMonths), 2, RoundingMode.DOWN);

        BigDecimal principalBeforeLast = principalPer.multiply(BigDecimal.valueOf(termMonths - 1L));
        BigDecimal interestBeforeLast = interestPer.multiply(BigDecimal.valueOf(termMonths - 1L));
        BigDecimal lastPrincipal = principal.subtract(principalBeforeLast);
        BigDecimal lastInterest = totalInterest.subtract(interestBeforeLast);

        List<Installment> schedule = new ArrayList<>(termMonths);
        for (int n = 1; n <= termMonths; n++) {
            boolean last = n == termMonths;
            schedule.add(new Installment(
                    n,
                    firstDueDate.plusMonths(n - 1L),
                    last ? lastPrincipal : principalPer,
                    last ? lastInterest : interestPer));
        }
        return schedule;
    }
}
