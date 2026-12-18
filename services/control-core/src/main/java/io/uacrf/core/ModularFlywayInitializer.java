package io.uacrf.core;

import io.uacrf.outbox.TenantRlsDataSource;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Executes isolated per-module Flyway schema migrations in deterministic order before
 * TenantRlsDataSource wraps the connection pool or any repository runs queries.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ModularFlywayInitializer implements BeanPostProcessor {

    private static final Logger log = LoggerFactory.getLogger(ModularFlywayInitializer.class);

    private record ModuleMigration(String module, String schema) {}

    private static final List<ModuleMigration> MODULES = List.of(
            new ModuleMigration("identity", "foundation"),
            new ModuleMigration("catalog", "catalog"),
            new ModuleMigration("evidence", "evidence"),
            new ModuleMigration("graph", "graph"),
            new ModuleMigration("assessment", "assessment"),
            new ModuleMigration("objectives", "objectives"),
            new ModuleMigration("policy", "policy"),
            new ModuleMigration("knowledge", "knowledge"),
            new ModuleMigration("reporting", "reporting")
    );

    private final AtomicBoolean migrated = new AtomicBoolean(false);

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource ds && !(ds instanceof TenantRlsDataSource) && migrated.compareAndSet(false, true)) {
            migrateAllModules(ds);
        }
        return bean;
    }

    private void migrateAllModules(DataSource dataSource) {
        for (ModuleMigration mod : MODULES) {
            log.info("Running Spring Modulith Flyway migration for module={} schema={}", mod.module(), mod.schema());
            Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration/" + mod.module())
                    .schemas(mod.schema())
                    .defaultSchema(mod.schema())
                    .table("flyway_schema_history_" + mod.module())
                    .createSchemas(true)
                    .load()
                    .migrate();
        }
    }
}
