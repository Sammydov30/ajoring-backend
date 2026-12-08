package com.ajoring.api.member;

/**
 * Membership counts for the admin member-portfolio report. A neutral read model
 * the report module composes; it carries no presentation concerns.
 */
public record MemberStats(
        long total,
        long pending,
        long approved,
        long rejected
) {
}
