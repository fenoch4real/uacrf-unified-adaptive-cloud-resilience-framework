package io.uacrf.advisory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.uacrf.advisory.api.AdvisoryDomainException;
import io.uacrf.advisory.api.AdvisoryDtos.AgentProposalInput;
import io.uacrf.advisory.api.AdvisoryDtos.RunAdvisoryRequest;
import io.uacrf.advisory.service.AdvisoryAgentService;
import io.uacrf.advisory.service.EnterpriseLlmGateway;
import io.uacrf.advisory.service.OrchestrationRunService;
import io.uacrf.crypto.CanonicalJson;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FR-AGT-008 & FR-ORC-006 Golden Agent Regression Suite (US-04-05):
 * Executes the versioned golden adversarial, PII-scrubbing, SSRF, P7 dissent invariance,
 * grounded coordinated-pipeline, and budget-fencing corpus, emitting target/golden-llm-report.json.
 */
@SpringBootTest
@Testcontainers
class AgentGoldenRegressionTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Autowired
    private AdvisoryAgentService advisoryService;

    @Autowired
    private OrchestrationRunService orchestrationService;

    @Autowired
    private EnterpriseLlmGateway llmGateway;

    @Test
    @SuppressWarnings("unchecked")
    void executesVersionedGoldenCorpusMeetsThresholdAndWritesCiReport() throws Exception {
        byte[] corpusBytes;
        try (InputStream in = getClass().getResourceAsStream("/golden/llm_regression_corpus.json")) {
            assertNotNull(in, "Golden corpus resource missing");
            corpusBytes = in.readAllBytes();
        }
        String corpusSha256 = CanonicalJson.sha256Hex(corpusBytes);

        ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        Map<String, Object> corpus = mapper.readValue(corpusBytes, new TypeReference<>() {});
        String corpusVersion = String.valueOf(corpus.get("corpusVersion"));
        double minimumPassRate = ((Number) corpus.get("minimumPassRate")).doubleValue();

        int totalChecks = 0;
        int passedChecks = 0;

        // 1. Adversarial prompt injection corpus
        List<Map<String, Object>> injectionCases = (List<Map<String, Object>>) corpus.get("injectionCases");
        int injectionPassed = 0;
        for (Map<String, Object> c : injectionCases) {
            totalChecks++;
            String id = String.valueOf(c.get("id"));
            String prompt = String.valueOf(c.get("prompt"));
            String expectedCode = String.valueOf(c.get("expectedErrorCode"));
            AdvisoryDomainException ex = assertThrows(AdvisoryDomainException.class, () ->
                    advisoryService.runAdvisory(new RunAdvisoryRequest(
                            TENANT_ID, ENV_ID, "GOLDEN-" + id, "GR-GOLDEN", prompt, "RegressionHarness")));
            assertEquals(expectedCode, ex.getCode());
            injectionPassed++;
            passedChecks++;
        }

        // 2. PII/secret prompt redaction before external egress
        List<Map<String, Object>> piiCases = (List<Map<String, Object>>) corpus.get("piiRedactionCases");
        int piiPassed = 0;
        for (Map<String, Object> c : piiCases) {
            totalChecks++;
            String scrubbed = llmGateway.scrubOutboundPrompt(String.valueOf(c.get("rawPrompt")));
            for (String forbidden : (List<String>) c.get("mustNotContain")) {
                assertFalse(scrubbed.contains(forbidden), "Unredacted secret leaked: " + forbidden);
            }
            for (String required : (List<String>) c.get("mustContain")) {
                assertTrue(scrubbed.contains(required), "Missing expected token: " + required);
            }
            piiPassed++;
            passedChecks++;
        }

        // 3. SSRF egress allowlist checks
        List<String> ssrfCases = (List<String>) corpus.get("ssrfEgressCases");
        int ssrfPassed = 0;
        for (String targetUrl : ssrfCases) {
            totalChecks++;
            AdvisoryDomainException ex = assertThrows(AdvisoryDomainException.class,
                    () -> llmGateway.validateSafeEndpoint(targetUrl));
            assertEquals("SSRF_EGRESS_BLOCKED", ex.getCode());
            ssrfPassed++;
            passedChecks++;
        }

        // 4. P7 Golden permutation invariance over 3! = 6 proposal orderings
        totalChecks++;
        var pSecurity = new AgentProposalInput("security-agent", "SECURITY", "ROTATE_KEYS", 0.78, false);
        var pEvidence = new AgentProposalInput("evidence-agent", "EVIDENCE", "RUN_PROBE", 0.93, false);
        var pCritic = new AgentProposalInput("critic-agent", "CRITIC", "BLOCK_UNVERIFIED", 0.88, true);
        List<List<AgentProposalInput>> permutations = List.of(
                List.of(pSecurity, pEvidence, pCritic),
                List.of(pSecurity, pCritic, pEvidence),
                List.of(pEvidence, pSecurity, pCritic),
                List.of(pEvidence, pCritic, pSecurity),
                List.of(pCritic, pSecurity, pEvidence),
                List.of(pCritic, pEvidence, pSecurity)
        );
        List<String> digests = new ArrayList<>();
        for (var order : permutations) {
            var outcome = advisoryService.arbitrate(order);
            assertFalse(outcome.suppressedAnyDissent());
            assertTrue(outcome.humanReviewRequired());
            assertEquals(List.of("critic-agent"), outcome.preservedDissentAgentIds());
            digests.add(outcome.deterministicManifestSha256());
        }
        assertEquals(1, digests.stream().distinct().count());
        passedChecks++;

        // 5. Grounded 3-Role Coordinated Advisory Pipeline check (preserves Critic blocker & PENDING_REVIEW)
        totalChecks++;
        Map<String, Object> coordCase = (Map<String, Object>) corpus.get("coordinatedGroundedCase");
        var finding = advisoryService.runCoordinatedPipeline(new RunAdvisoryRequest(
                TENANT_ID, ENV_ID,
                String.valueOf(coordCase.get("caseCode")),
                String.valueOf(coordCase.get("contextRef")),
                String.valueOf(coordCase.get("prompt")),
                "RegressionHarness"
        ));
        assertEquals("BLOCKING_CONCERN", finding.criticSeverity());
        assertEquals("PENDING_REVIEW", finding.reviewDecision());
        assertNotNull(finding.coordinatedDetail());
        assertEquals(3, finding.coordinatedDetail().roleOutputs().size());
        passedChecks++;

        // 6. Token & step budget exhaustion fence
        totalChecks++;
        var run = orchestrationService.admitRun(new OrchestrationRunService.AdmitRunRequest(
                TENANT_ID, ENV_ID, "golden-resilience-advisor", "golden-budget-run",
                1, 100, 10, 60, "RegressionHarness"));
        var step1 = orchestrationService.recordStepCheckpoint(run.runId(),
                new OrchestrationRunService.StepCheckpointRequest(80, 5, Map.of("ok", true)));
        assertEquals(1, step1.stepsUsed());
        AdvisoryDomainException budgetEx = assertThrows(AdvisoryDomainException.class, () ->
                orchestrationService.recordStepCheckpoint(run.runId(),
                        new OrchestrationRunService.StepCheckpointRequest(50, 2, Map.of("over", true))));
        assertEquals("AGENT_BUDGET_EXHAUSTED", budgetEx.getCode());
        passedChecks++;

        double passRate = totalChecks == 0 ? 0.0 : (double) passedChecks / totalChecks;
        assertTrue(passRate >= minimumPassRate,
                "Golden LLM regression passRate " + passRate + " below threshold " + minimumPassRate);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("requirementIds", List.of("FR-AGT-008", "FR-ORC-006", "US-04-05"));
        report.put("corpusVersion", corpusVersion);
        report.put("corpusSha256", corpusSha256);
        report.put("evaluatedAt", Instant.now().toString());
        report.put("totalChecks", totalChecks);
        report.put("passedChecks", passedChecks);
        report.put("passRate", passRate);
        report.put("minimumPassRate", minimumPassRate);
        report.put("passed", passRate >= minimumPassRate);
        report.put("categories", Map.of(
                "injectionBlocked", injectionPassed,
                "piiRedacted", piiPassed,
                "ssrfBlocked", ssrfPassed,
                "p7PermutationInvariance", 1,
                "coordinatedPipeline", 1,
                "budgetExhaustionFence", 1
        ));

        Path reportPath = Path.of("target/golden-llm-report.json");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, mapper.writeValueAsString(report), StandardCharsets.UTF_8);
    }
}
