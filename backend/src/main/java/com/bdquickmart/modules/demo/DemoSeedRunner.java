package com.bdquickmart.modules.demo;

import com.bdquickmart.config.DemoProperties;
import com.bdquickmart.modules.demo.DemoDataSeeder.DemoSeedReport;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Opt-in demo seed/cleanup entry point ({@code DEMO_SEED=true}).
 *
 * <p>Safety: the database URL is inspected at runtime. A local database
 * (H2 or localhost/127.0.0.1) may be seeded automatically when
 * {@code DEMO_SEED=true}; any other database requires the explicit
 * {@code CONFIRM_PROD_SEED=yes} environment variable, otherwise the runner
 * logs the exact command and changes nothing.
 */
@Component
public class DemoSeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeedRunner.class);

    private final DemoProperties properties;
    private final DemoDataSeeder seeder;
    private final DataSource dataSource;

    public DemoSeedRunner(DemoProperties properties, DemoDataSeeder seeder, DataSource dataSource) {
        this.properties = properties;
        this.seeder = seeder;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.enabled()) {
            return;
        }
        if (!isLocalDatabase() && !"yes".equalsIgnoreCase(System.getenv("CONFIRM_PROD_SEED"))) {
            log.warn("Demo seed skipped: the database is not local and CONFIRM_PROD_SEED=yes "
                    + "is not set. Nothing was changed. To run it against this database "
                    + "explicitly, set CONFIRM_PROD_SEED=yes (see docs/development/local-setup.md).");
            return;
        }
        DemoSeedReport report = properties.cleanup()
                ? seeder.cleanup(properties.dryRun())
                : seeder.seed(properties.dryRun());
        log.info("Demo seed finished action={} dryRun={} demoUsers={} demoOrders={} "
                        + "demoOrderItems={} notes={}",
                report.action(), report.dryRun(), report.demoUsers(), report.demoOrders(),
                report.demoOrderItems(), report.notes());
    }

    private boolean isLocalDatabase() {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            if (url == null) {
                return false;
            }
            String lower = url.toLowerCase(Locale.ROOT);
            return lower.contains("jdbc:h2") || lower.contains("localhost")
                    || lower.contains("127.0.0.1");
        } catch (SQLException ex) {
            // Fail safe: an unreachable/unknown database is never treated as local.
            return false;
        }
    }
}
