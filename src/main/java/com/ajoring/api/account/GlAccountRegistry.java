package com.ajoring.api.account;

import com.ajoring.api.shared.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Resolves internal general-ledger account ids by type. GL accounts are seeded
 * once by migration and never change, so their ids are cached (see
 * {@link CacheConfig}). Lives in its own bean so the cache is applied even when
 * called from within the account module (a {@code @Cacheable} method called on
 * {@code this} would bypass the proxy and the cache).
 */
@Service
public class GlAccountRegistry {

    private final AccountRepository accounts;

    public GlAccountRegistry(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Cacheable(CacheConfig.GL_ACCOUNT_IDS)
    public Long idOf(AccountType type) {
        return accounts.findByType(type)
                .map(Account::getId)
                .orElseThrow(() -> new IllegalStateException("Missing GL account: " + type));
    }
}
