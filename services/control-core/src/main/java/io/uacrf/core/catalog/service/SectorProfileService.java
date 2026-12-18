package io.uacrf.core.catalog.service;

import io.uacrf.core.catalog.api.CatalogDomainException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Manages NJBEI 2026 Critical Sector Profiles (Table 7 & Table 8):
 * maps tenant environments to sector compliance baselines, governed-autonomy ceilings (0..4),
 * and mandatory two-person approval guardrails without subjective numeric weights.
 */
@Service
public class SectorProfileService {

    private final JdbcTemplate jdbc;

    public SectorProfileService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<SectorTemplateDto> TEMPLATE_MAPPER = (rs, n) -> new SectorTemplateDto(
            rs.getString("sector_code"),
            rs.getString("display_name"),
            rs.getString("critical_outcome"),
            rs.getString("dominant_cross_layer_risk"),
            rs.getString("governed_response_pattern"),
            Arrays.asList(rs.getString("recommended_frameworks").split(",")),
            rs.getInt("max_autonomy_level"),
            rs.getBoolean("requires_dual_approval")
    );

    public List<SectorTemplateDto> listTemplates() {
        return jdbc.query("""
                SELECT sector_code, display_name, critical_outcome, dominant_cross_layer_risk,
                       governed_response_pattern, recommended_frameworks, max_autonomy_level,
                       requires_dual_approval
                FROM catalog.sector_template
                ORDER BY sector_code
                """, TEMPLATE_MAPPER);
    }

    public TenantSectorProfileDto getTenantProfile(UUID tenantId, UUID environmentId) {
        var rows = jdbc.query("""
                SELECT p.tenant_id, p.environment_id, p.sector_code, t.display_name,
                       t.recommended_frameworks, p.max_autonomy_level, p.requires_dual_approval,
                       p.updated_by, p.updated_at
                FROM catalog.tenant_sector_profile p
                JOIN catalog.sector_template t ON t.sector_code = p.sector_code
                WHERE p.tenant_id = ? AND p.environment_id = ?
                """, (rs, n) -> new TenantSectorProfileDto(
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getString("sector_code"),
                rs.getString("display_name"),
                Arrays.asList(rs.getString("recommended_frameworks").split(",")),
                rs.getInt("max_autonomy_level"),
                rs.getBoolean("requires_dual_approval"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant()
        ), tenantId, environmentId);

        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        return new TenantSectorProfileDto(
                tenantId, environmentId, "GENERAL_ENTERPRISE", "General Enterprise Cloud",
                List.of("SOC 2", "ISO 27001", "GDPR / CCPA", "ISO 42001"),
                3, true, "default", Instant.now()
        );
    }

    @Transactional
    public TenantSectorProfileDto upsertTenantProfile(UUID actorId, UpsertTenantSectorRequest req) {
        String code = req.sectorCode().trim().toUpperCase(Locale.ROOT);
        var templates = jdbc.query("""
                SELECT sector_code, display_name, critical_outcome, dominant_cross_layer_risk,
                       governed_response_pattern, recommended_frameworks, max_autonomy_level,
                       requires_dual_approval
                FROM catalog.sector_template WHERE sector_code = ?
                """, TEMPLATE_MAPPER, code);
        if (templates.isEmpty()) {
            throw new CatalogDomainException(HttpStatus.BAD_REQUEST, "UNKNOWN_SECTOR_CODE",
                    "Unknown sector profile code: " + req.sectorCode());
        }
        SectorTemplateDto template = templates.getFirst();

        int maxAutonomy = req.maxAutonomyLevel() != null
                ? req.maxAutonomyLevel()
                : template.maxAutonomyLevel();
        boolean dualApproval = req.requiresDualApproval() != null
                ? req.requiresDualApproval()
                : template.requiresDualApproval();

        if (maxAutonomy >= 3 && !dualApproval) {
            throw new CatalogDomainException(HttpStatus.BAD_REQUEST, "DUAL_APPROVAL_REQUIRED",
                    "High-impact autonomy levels (3+) require two-person approval custody.");
        }

        String updater = actorId != null ? actorId.toString() : "platform-operator";

        jdbc.update("""
                INSERT INTO catalog.tenant_sector_profile (
                    tenant_id, environment_id, sector_code, max_autonomy_level,
                    requires_dual_approval, updated_by, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id, environment_id) DO UPDATE SET
                    sector_code = EXCLUDED.sector_code,
                    max_autonomy_level = EXCLUDED.max_autonomy_level,
                    requires_dual_approval = EXCLUDED.requires_dual_approval,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = now()
                """,
                req.tenantId(), req.environmentId(), code, maxAutonomy, dualApproval, updater);

        return getTenantProfile(req.tenantId(), req.environmentId());
    }

    public record SectorTemplateDto(
            String sectorCode,
            String displayName,
            String criticalOutcome,
            String dominantCrossLayerRisk,
            String governedResponsePattern,
            List<String> recommendedFrameworks,
            int maxAutonomyLevel,
            boolean requiresDualApproval
    ) {
    }

    public record TenantSectorProfileDto(
            UUID tenantId,
            UUID environmentId,
            String sectorCode,
            String displayName,
            List<String> recommendedFrameworks,
            int maxAutonomyLevel,
            boolean requiresDualApproval,
            String updatedBy,
            Instant updatedAt
    ) {
    }

    public record UpsertTenantSectorRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String sectorCode,
            @Min(0) @Max(4) Integer maxAutonomyLevel,
            Boolean requiresDualApproval
    ) {
    }
}
