package io.uacrf.outbox;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Config-gated non-production endpoint ({@code uacrf.sandbox.flush-enabled=true})
 * that resets operational records scoped strictly to {@code (tenantId, environmentId)}
 * while preserving system lookup tables, WORM {@code object_blob}s, consumed nonces,
 * and {@code foundation.*} identity registries.
 */
@RestController
public class SandboxFlushController {

    private static final Set<String> EXCLUDED_SCHEMAS = Set.of(
            "pg_catalog", "information_schema", "public", "foundation"
    );
    private static final Set<String> EXCLUDED_TABLES = Set.of(
            "flyway_schema_history", "sector_template", "object_blob", "consumed_nonce"
    );

    private final JdbcTemplate jdbc;
    private final List<SandboxEnvironmentResetHook> hooks;

    public SandboxFlushController(DataSource dataSource, List<SandboxEnvironmentResetHook> hooks) {
        this.jdbc = dataSource != null ? new JdbcTemplate(dataSource) : null;
        this.hooks = hooks != null ? hooks : List.of();
    }

    @PostMapping("/v1/internal/sandbox/flush")
    public Map<String, Object> flushEnvironment(@RequestParam UUID tenantId,
                                                @RequestParam UUID environmentId) {
        if (jdbc == null) {
            for (SandboxEnvironmentResetHook hook : hooks) {
                hook.onFlushEnvironment(tenantId, environmentId);
            }
            return Map.of("status", "FLUSHED", "tenantId", tenantId.toString(),
                    "environmentId", environmentId.toString(), "deletedRows", 0);
        }
        UUID previousTenant = TenantContext.getTenantId();
        TenantContext.setTenantId(tenantId);
        try {
            int deletedRows = 0;
            deletedRows += deleteDependentLeafIfPresent(
                    "assessment", "assessment_finding",
                    "DELETE FROM assessment.assessment_finding WHERE assessment_id IN " +
                            "(SELECT assessment_id FROM assessment.resilience_assessment WHERE tenant_id = ? AND environment_id = ?)",
                    tenantId, environmentId
            );
            deletedRows += deleteDependentLeafIfPresent(
                    "catalog", "journey_impact_dimension",
                    "DELETE FROM catalog.journey_impact_dimension WHERE profile_id IN " +
                            "(SELECT profile_id FROM catalog.journey_impact_profile WHERE tenant_id = ? AND environment_id = ?)",
                    tenantId, environmentId
            );

            List<TableRef> remaining = new ArrayList<>(discoverEnvironmentTables());
            Map<String, Integer> tableCounts = new LinkedHashMap<>();

            for (int pass = 0; pass < 5 && !remaining.isEmpty(); pass++) {
                Iterator<TableRef> it = remaining.iterator();
                while (it.hasNext()) {
                    TableRef tbl = it.next();
                    try {
                        String sql = "DELETE FROM " + quoteIdent(tbl.schema()) + "." + quoteIdent(tbl.table())
                                + " WHERE tenant_id = ? AND environment_id = ?";
                        int rows = jdbc.update(sql, tenantId, environmentId);
                        deletedRows += rows;
                        if (rows > 0) {
                            tableCounts.put(tbl.schema() + "." + tbl.table(), rows);
                        }
                        it.remove();
                    } catch (DataIntegrityViolationException ex) {
                        // Retry on next pass after child tables referencing this table are deleted
                    }
                }
            }

            for (SandboxEnvironmentResetHook hook : hooks) {
                hook.onFlushEnvironment(tenantId, environmentId);
            }

            return Map.of(
                    "status", "FLUSHED",
                    "tenantId", tenantId.toString(),
                    "environmentId", environmentId.toString(),
                    "deletedRows", deletedRows,
                    "clearedTables", tableCounts,
                    "unresolvedTables", remaining.stream().map(t -> t.schema() + "." + t.table()).toList()
            );
        } finally {
            if (previousTenant != null) {
                TenantContext.setTenantId(previousTenant);
            } else {
                TenantContext.clear();
            }
        }
    }

    private int deleteDependentLeafIfPresent(String schema, String table, String deleteSql,
                                             UUID tenantId, UUID environmentId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = ? AND table_name = ?
                """, Integer.class, schema, table);
        if (count != null && count > 0) {
            return jdbc.update(deleteSql, tenantId, environmentId);
        }
        return 0;
    }

    private List<TableRef> discoverEnvironmentTables() {
        List<TableRef> list = jdbc.query("""
                SELECT c1.table_schema, c1.table_name
                FROM information_schema.columns c1
                JOIN information_schema.columns c2
                  ON c1.table_schema = c2.table_schema
                 AND c1.table_name = c2.table_name
                WHERE c1.column_name = 'tenant_id'
                  AND c2.column_name = 'environment_id'
                  AND c1.table_schema NOT IN ('pg_catalog', 'information_schema', 'public', 'foundation')
                ORDER BY c1.table_schema, c1.table_name DESC
                """, (rs, rowNum) -> new TableRef(rs.getString("table_schema"), rs.getString("table_name")));

        return list.stream()
                .filter(t -> !EXCLUDED_SCHEMAS.contains(t.schema()) && !EXCLUDED_TABLES.contains(t.table()))
                .toList();
    }

    private static String quoteIdent(String ident) {
        if (!ident.matches("[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("Invalid SQL identifier: " + ident);
        }
        return "\"" + ident + "\"";
    }

    private record TableRef(String schema, String table) {
    }
}
