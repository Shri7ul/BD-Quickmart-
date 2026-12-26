package com.bdquickmart.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Demo-data seeder/cleanup switches (all off by default).
 *
 * <p>Environment: {@code DEMO_SEED=true} enables the runner,
 * {@code DEMO_SEED_DRY_RUN=true} reports counts without writing,
 * {@code DEMO_SEED_CLEANUP=true} removes demo rows instead of creating them.
 * The runner only touches rows it owns ({@code demo-*@example.test} users and
 * orders whose idempotency key starts with {@code demo-seed-}). On a
 * non-local database it refuses to run unless {@code CONFIRM_PROD_SEED=yes}.
 */
@ConfigurationProperties(prefix = "app.demo")
public record DemoProperties(boolean enabled, boolean dryRun, boolean cleanup) {
}
