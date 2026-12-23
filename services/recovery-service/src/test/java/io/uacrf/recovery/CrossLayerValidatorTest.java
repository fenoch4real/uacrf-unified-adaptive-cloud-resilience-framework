package io.uacrf.recovery;

import io.uacrf.recovery.service.CrossLayerValidator;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CrossLayerValidatorTest {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Test
    void evaluatesLiveTelemetryAndSyntheticProbeFailClosedAndPreservesDryRunPreview() {
        RestClient.Builder objBuilder = RestClient.builder().baseUrl("http://s05.local");
        MockRestServiceServer objServer = MockRestServiceServer.bindTo(objBuilder).build();

        RestClient.Builder evBuilder = RestClient.builder().baseUrl("http://s04.local");
        MockRestServiceServer evServer = MockRestServiceServer.bindTo(evBuilder).build();

        RestClient.Builder probeBuilder = RestClient.builder();
        MockRestServiceServer probeServer = MockRestServiceServer.bindTo(probeBuilder).build();

        CrossLayerValidator validator = new CrossLayerValidator();
        validator.setClientsForTesting(
                objBuilder.build(),
                evBuilder.build(),
                probeBuilder.build(),
                "http://probe.local/healthz"
        );

        // 1. Healthy S05/S04 + 200 synthetic probe passes
        objServer.expect(requestTo("http://s05.local/v1/control/evaluations?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","riskState":"HEALTHY","summary":"Error rate 0.12%"}]
                        """, MediaType.APPLICATION_JSON));
        evServer.expect(requestTo("http://s04.local/v1/evidence/packages?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","recoveryReadiness":"QUALIFIED","availableCount":4,"totalRequiredCount":4}]
                        """, MediaType.APPLICATION_JSON));
        probeServer.expect(requestTo("http://probe.local/healthz"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));

        var green = validator.validateExecution(TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT", false, false);
        assertTrue(green.passed());
        assertTrue(green.steps().stream().anyMatch(s -> s.detail().contains("S05 live evaluation riskState=HEALTHY")));
        assertTrue(green.steps().stream().anyMatch(s -> s.detail().contains("S04 evidence package readiness=QUALIFIED")));
        assertTrue(green.steps().stream().anyMatch(s -> s.detail().contains("Live HTTP synthetic probe (http://probe.local/healthz) returned HTTP 200")));
        objServer.verify();
        evServer.verify();
        probeServer.verify();

        // 2. Live S05 BROKEN + S04 DISQUALIFIED + 503 synthetic probe fail mandatory checks
        objServer.reset();
        evServer.reset();
        probeServer.reset();

        objServer.expect(requestTo("http://s05.local/v1/control/evaluations?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","riskState":"BROKEN","summary":"5xx spike"}]
                        """, MediaType.APPLICATION_JSON));
        evServer.expect(requestTo("http://s04.local/v1/evidence/packages?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","recoveryReadiness":"DISQUALIFIED","availableCount":1,"totalRequiredCount":4}]
                        """, MediaType.APPLICATION_JSON));
        probeServer.expect(requestTo("http://probe.local/healthz"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var failed = validator.validateExecution(TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT", false, false);
        assertFalse(failed.passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("APPLICATION")).findFirst().orElseThrow().passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("DATA")).findFirst().orElseThrow().passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("SLO")).findFirst().orElseThrow().passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("JOURNEY_PROBE")).findFirst().orElseThrow().passed());
        objServer.verify();
        evServer.verify();
        probeServer.verify();

        // 3. Dry-run preview keeps [PROPOSED HITL DRY-RUN PREVIEW] prefix even when live telemetry is degraded
        objServer.reset();
        evServer.reset();
        probeServer.reset();
        objServer.expect(requestTo("http://s05.local/v1/control/evaluations?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","riskState":"BROKEN","summary":"Dry run preview"}]
                        """, MediaType.APPLICATION_JSON));
        evServer.expect(requestTo("http://s04.local/v1/evidence/packages?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        [{"serviceCanonicalId":"urn:uacrf:svc:checkout","recoveryReadiness":"DISQUALIFIED","availableCount":1,"totalRequiredCount":4}]
                        """, MediaType.APPLICATION_JSON));
        probeServer.expect(requestTo("http://probe.local/healthz"))
                .andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));

        var preview = validator.validateExecution(TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT", false, true);
        assertTrue(preview.passed());
        assertTrue(preview.steps().stream().allMatch(s -> s.detail().startsWith("[PROPOSED HITL DRY-RUN PREVIEW] ")));
    }

    @Test
    void detectsLiveGraphDriftAndOpaOutageAcrossPlatformAndSecurityLayers() {
        RestClient.Builder objBuilder = RestClient.builder().baseUrl("http://core.local");
        MockRestServiceServer coreServer = MockRestServiceServer.bindTo(objBuilder).build();

        RestClient.Builder discBuilder = RestClient.builder().baseUrl("http://disc.local");
        MockRestServiceServer discServer = MockRestServiceServer.bindTo(discBuilder).build();

        RestClient.Builder advBuilder = RestClient.builder().baseUrl("http://adv.local");
        MockRestServiceServer advServer = MockRestServiceServer.bindTo(advBuilder).build();

        CrossLayerValidator validator = new CrossLayerValidator();
        validator.setClientsForTesting(
                objBuilder.build(),
                objBuilder.build(),
                null,
                discBuilder.build(),
                advBuilder.build(),
                ""
        );

        coreServer.expect(requestTo("http://core.local/v1/control/evaluations?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        coreServer.expect(requestTo("http://core.local/v1/evidence/packages?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        discServer.expect(requestTo("http://disc.local/v1/connections?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        [{"connectionId":"1","provider":"OCI","status":"VERIFIED_READ_ONLY"}]
                        """, MediaType.APPLICATION_JSON));
        coreServer.expect(requestTo("http://core.local/v1/graph/reconcile?tenantId=" + TENANT_ID + "&environmentId=" + ENV_ID))
                .andRespond(withSuccess("""
                        {"status":"DRIFTED"}
                        """, MediaType.APPLICATION_JSON));
        coreServer.expect(requestTo("http://core.local/v1/policy/status"))
                .andRespond(withSuccess("""
                        {"opaReachable":false,"enabled":true,"evaluationMode":"OPA_UNAVAILABLE"}
                        """, MediaType.APPLICATION_JSON));
        advServer.expect(requestTo("http://adv.local/v1/advisory/config"))
                .andRespond(withSuccess("""
                        {"groundingEnabled":true}
                        """, MediaType.APPLICATION_JSON));

        var failed = validator.validateExecution(TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT", false, false);
        assertFalse(failed.passed());
        assertTrue(failed.steps().stream().filter(s -> s.layer().equals("INFRASTRUCTURE")).findFirst().orElseThrow().passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("PLATFORM")).findFirst().orElseThrow().passed());
        assertFalse(failed.steps().stream().filter(s -> s.layer().equals("SECURITY")).findFirst().orElseThrow().passed());
        coreServer.verify();
        discServer.verify();
        advServer.verify();
    }
}
