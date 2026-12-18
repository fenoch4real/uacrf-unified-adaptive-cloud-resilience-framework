package io.uacrf.core.reporting.service;

import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.reporting.api.ReportingDomainException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * S14 Commercial Qualification, Onboarding RACI, QVR/Renewal Lifecycle, ERP P&L Export,
 * and OSCAL 1.1.2 SSP Evidence Generator (FR-PRD-002/006/008/010, ED-REG-BOUNDARY).
 */
@Service
public class CommercialLifecycleService {

    private static final List<String> STAGE_ORDER = List.of(
            "QUALIFIED", "ONBOARDING", "ACTIVE", "QVR_SCHEDULED", "RENEWAL_REVIEW", "OFFBOARDED"
    );

    private final JdbcTemplate jdbc;
    private final ComplianceAssuranceService assuranceService;
    private final CommercialFinOpsService finOpsService;

    public CommercialLifecycleService(JdbcTemplate jdbc,
                                      ComplianceAssuranceService assuranceService,
                                      CommercialFinOpsService finOpsService) {
        this.jdbc = jdbc;
        this.assuranceService = assuranceService;
        this.finOpsService = finOpsService;
    }

    private static final RowMapper<EngagementDto> MAPPER = (rs, rowNum) -> new EngagementDto(
            rs.getObject("engagement_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("environment_id", UUID.class),
            rs.getString("account_name"),
            rs.getString("target_segment"),
            rs.getString("buyer_name"),
            rs.getString("champion_name"),
            rs.getString("funded_problem"),
            rs.getString("critical_journey_name"),
            rs.getString("current_tools"),
            rs.getString("security_blockers"),
            rs.getString("raci_owner"),
            rs.getString("raci_dependency"),
            rs.getString("raci_access"),
            rs.getString("raci_evidence"),
            rs.getString("raci_validation"),
            rs.getString("raci_approval"),
            rs.getString("onboarding_stage"),
            rs.getObject("qvr_next_date", LocalDate.class),
            rs.getObject("renewal_date", LocalDate.class),
            rs.getBigDecimal("labor_hours"),
            rs.getBigDecimal("labor_cost_usd"),
            rs.getBigDecimal("partner_cost_usd"),
            rs.getBigDecimal("contracted_revenue_usd"),
            rs.getBigDecimal("net_margin_usd"),
            rs.getTimestamp("created_at").toInstant()
    );

    public List<EngagementDto> listEngagements(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM reporting.commercial_engagement
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY created_at DESC
                """, MAPPER, tenantId, environmentId);
    }

    @Transactional
    public EngagementDto upsertEngagement(CreateEngagementRequest req) {
        UUID id = UUID.randomUUID();
        BigDecimal laborCost = nonNeg(req.laborCostUsd());
        BigDecimal partnerCost = nonNeg(req.partnerCostUsd());
        BigDecimal revenue = nonNeg(req.contractedRevenueUsd());
        BigDecimal netMargin = revenue.subtract(laborCost).subtract(partnerCost);
        LocalDate qvr = req.qvrNextDate() != null ? req.qvrNextDate() : LocalDate.now().plusDays(90);
        LocalDate renewal = req.renewalDate() != null ? req.renewalDate() : LocalDate.now().plusDays(365);

        jdbc.update("""
                INSERT INTO reporting.commercial_engagement (
                    engagement_id, tenant_id, environment_id, account_name, target_segment, buyer_name,
                    champion_name, funded_problem, critical_journey_name, current_tools, security_blockers,
                    raci_owner, raci_dependency, raci_access, raci_evidence, raci_validation, raci_approval,
                    onboarding_stage, qvr_next_date, renewal_date,
                    labor_hours, labor_cost_usd, partner_cost_usd, contracted_revenue_usd, net_margin_usd
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'QUALIFIED', ?, ?, ?, ?, ?, ?, ?)
                """, id, req.tenantId(), req.environmentId(), req.accountName().trim(),
                req.targetSegment().trim(), req.buyerName().trim(), req.championName().trim(),
                req.fundedProblem().trim(), req.criticalJourneyName().trim(),
                defaultText(req.currentTools(), "OTel, Terraform"),
                defaultText(req.securityBlockers(), "None"),
                req.raciOwner().trim(), req.raciDependency().trim(), req.raciAccess().trim(),
                req.raciEvidence().trim(), req.raciValidation().trim(), req.raciApproval().trim(),
                qvr, renewal, nonNeg(req.laborHours()), laborCost, partnerCost, revenue, netMargin);

        return findById(id, req.tenantId(), req.environmentId());
    }

    @Transactional
    public EngagementDto advanceStage(UUID engagementId, UUID tenantId, UUID environmentId, String targetStage) {
        EngagementDto current = findById(engagementId, tenantId, environmentId);
        if (!STAGE_ORDER.contains(targetStage)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_LIFECYCLE_STAGE",
                    "Unsupported stage: " + targetStage);
        }
        if (current.raciOwner().isBlank() || current.raciAccess().isBlank() || current.raciApproval().isBlank()) {
            throw new ReportingDomainException(HttpStatus.CONFLICT, "RACI_INCOMPLETE",
                    "Owner, Access, and Approval RACI roles must be assigned prior to advancing stage.");
        }
        jdbc.update("""
                UPDATE reporting.commercial_engagement
                SET onboarding_stage = ?
                WHERE engagement_id = ? AND tenant_id = ? AND environment_id = ?
                """, targetStage, engagementId, tenantId, environmentId);
        return findById(engagementId, tenantId, environmentId);
    }

    public String exportErpCsv(UUID tenantId, UUID environmentId) {
        List<EngagementDto> engagements = listEngagements(tenantId, environmentId);
        List<CommercialFinOpsService.FinOpsAllocationDto> finops = finOpsService.listFinOps(tenantId, environmentId);
        StringBuilder sb = new StringBuilder();
        sb.append("record_type,account_or_provider,stage_or_category,labor_hours,labor_cost_usd,partner_cost_usd,platform_est_usd,contracted_revenue_usd,net_margin_usd\n");
        for (EngagementDto e : engagements) {
            sb.append(String.format("ENGAGEMENT,%s,%s,%s,%s,%s,0.00,%s,%s%n",
                    escapeCsv(e.accountName()), escapeCsv(e.onboardingStage()),
                    e.laborHours(), e.laborCostUsd(), e.partnerCostUsd(),
                    e.contractedRevenueUsd(), e.netMarginUsd()));
        }
        for (var f : finops) {
            sb.append(String.format("FINOPS_CLOUD,%s,%s,0,0.00,0.00,%s,0.00,-%s%n",
                    escapeCsv(f.cloudProvider()), escapeCsv(f.costCategory()),
                    f.estimatedUsd(), f.estimatedUsd()));
        }
        return sb.toString();
    }

    public Map<String, Object> generateOscalSsp(UUID tenantId, UUID environmentId) {
        var crosswalk = assuranceService.getComplianceCrosswalk(null);
        List<Map<String, Object>> controls = crosswalk.stream()
                .<Map<String, Object>>map(c -> Map.of(
                        "control-id", c.controlId(),
                        "framework", c.framework(),
                        "title", c.domain(),
                        "implementation-status", c.technicalStatus(),
                        "statement", c.uacrfEnforcementMechanism(),
                        "evidence-source", c.evidenceSource()
                ))
                .toList();

        Map<String, Object> ssp = new LinkedHashMap<>();
        ssp.put("system-security-plan", Map.of(
                "uuid", UUID.nameUUIDFromBytes(("oscal:" + tenantId + ":" + environmentId).getBytes(StandardCharsets.UTF_8)).toString(),
                "metadata", Map.of(
                        "title", "UACRF Regulated Boundary System Security Plan (OSCAL 1.1.2 Baseline)",
                        "version", "1.0.0",
                        "oscal-version", "1.1.2",
                        "last-modified", Instant.now().toString(),
                        "tenantId", tenantId.toString(),
                        "environmentId", environmentId.toString()
                ),
                "system-characteristics", Map.of(
                        "system-name", "Unified Adaptive Cloud Resilience Framework (UACRF)",
                        "security-sensitivity-level", "moderate-high-fips-profile",
                        "fips-rsa-min-bits", 3072,
                        "rls-isolated-databases", 12
                ),
                "control-implementation", Map.of(
                        "description", "Automated technical controls mapped to UACRF P1-P7 & CCF crosswalk.",
                        "implemented-requirements", controls
                )
        ));
        ssp.put("manifestSha256", CanonicalJson.sha256Hex(CanonicalJson.toJson(ssp).getBytes(StandardCharsets.UTF_8)));
        return ssp;
    }

    private EngagementDto findById(UUID id, UUID tenantId, UUID environmentId) {
        List<EngagementDto> rows = jdbc.query("""
                SELECT * FROM reporting.commercial_engagement
                WHERE engagement_id = ? AND tenant_id = ? AND environment_id = ?
                """, MAPPER, id, tenantId, environmentId);
        if (rows.isEmpty()) {
            throw new ReportingDomainException(HttpStatus.NOT_FOUND, "ENGAGEMENT_NOT_FOUND", "Engagement not found");
        }
        return rows.getFirst();
    }

    private static BigDecimal nonNeg(BigDecimal val) {
        return val != null && val.compareTo(BigDecimal.ZERO) >= 0 ? val : BigDecimal.ZERO;
    }

    private static String defaultText(String val, String fallback) {
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }

    private static String escapeCsv(String v) {
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    public record CreateEngagementRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String accountName,
            @NotBlank String targetSegment,
            @NotBlank String buyerName,
            @NotBlank String championName,
            @NotBlank String fundedProblem,
            @NotBlank String criticalJourneyName,
            String currentTools,
            String securityBlockers,
            @NotBlank String raciOwner,
            @NotBlank String raciDependency,
            @NotBlank String raciAccess,
            @NotBlank String raciEvidence,
            @NotBlank String raciValidation,
            @NotBlank String raciApproval,
            LocalDate qvrNextDate,
            LocalDate renewalDate,
            BigDecimal laborHours,
            BigDecimal laborCostUsd,
            BigDecimal partnerCostUsd,
            BigDecimal contractedRevenueUsd
    ) {
    }

    public record EngagementDto(
            UUID engagementId, UUID tenantId, UUID environmentId,
            String accountName, String targetSegment, String buyerName, String championName,
            String fundedProblem, String criticalJourneyName, String currentTools, String securityBlockers,
            String raciOwner, String raciDependency, String raciAccess, String raciEvidence,
            String raciValidation, String raciApproval, String onboardingStage,
            LocalDate qvrNextDate, LocalDate renewalDate,
            BigDecimal laborHours, BigDecimal laborCostUsd, BigDecimal partnerCostUsd,
            BigDecimal contractedRevenueUsd, BigDecimal netMarginUsd, Instant createdAt
    ) {
    }
}
