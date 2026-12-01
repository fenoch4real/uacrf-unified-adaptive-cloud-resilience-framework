package io.uacrf.recovery;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.adapter.CloudComputeScalingAdapter;
import io.uacrf.recovery.adapter.CloudTrafficFailoverAdapter;
import io.uacrf.recovery.adapter.OciLiveRecoveryGateway;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies toggle-gated OCI live recovery (Instance Pool scaling & Load Balancer backend drain)
 * using native OCI Request Signature v1 signing, strict NFR-SEC-003 isolation, SSRF guards, and P3 caps.
 */
class OciLiveRecoveryGatewayTests {

    private static BoundedRecoveryAuthorization sampleAuth(String actionType, int maxTargets, int maxTrafficPct) {
        return new BoundedRecoveryAuthorization(
                "1.0", UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                actionType, List.of("ocid1.instancepool.oc1.iad.pool123"),
                "11111111-1111-7111-8111-111111111111", "22222222-2222-7222-8222-222222222222",
                "rev-sample-001", "sha256:sub", maxTargets, maxTrafficPct, List.of("DELETE_DATA"),
                "val-plan", "comp-plan", "APPROVAL_REQUIRED",
                List.of("33333333-3333-7333-8333-333333333303"),
                "multi-cloud-compute-adapter", UUID.randomUUID().toString(),
                Instant.now(), Instant.now().plus(5, ChronoUnit.MINUTES)
        );
    }

    @Test
    void defaultsToDryRunAndFailsClosedWithoutSeparateOciExecutionCredentials() {
        OciLiveRecoveryGateway disabled = new OciLiveRecoveryGateway(
                false, "us-ashburn-1", "", "", "", "", "", "", "uacrf-exec", "ocid1.loadbalancer.oc1.iad.lb1", ""
        );
        CloudComputeScalingAdapter adapter = new CloudComputeScalingAdapter(null, null, null, disabled);
        var auth = sampleAuth("OCI_INSTANCE_POOL_SCALE", 2, 100);

        var dry = adapter.execute(auth, "ocid1.instancepool.oc1.iad.pool123", "3", false);
        assertTrue(dry.succeeded());
        assertTrue(dry.summary().startsWith("[DRY_RUN_SIMULATED]"));

        RecoveryDomainException disabledEx = assertThrows(RecoveryDomainException.class,
                () -> disabled.executeOciMutation(auth, "ocid1.instancepool.oc1.iad.pool123", "3"));
        assertEquals("OCI_LIVE_ADAPTER_DISABLED", disabledEx.getCode());

        OciLiveRecoveryGateway missingCreds = new OciLiveRecoveryGateway(
                true, "us-ashburn-1", "", "", "", "", "", "", "uacrf-exec", "ocid1.loadbalancer.oc1.iad.lb1", ""
        );
        RecoveryDomainException credsEx = assertThrows(RecoveryDomainException.class,
                () -> missingCreds.executeOciMutation(auth, "ocid1.instancepool.oc1.iad.pool123", "3"));
        assertEquals("MISSING_EXECUTION_CREDENTIALS", credsEx.getCode());
        assertEquals(HttpStatus.PRECONDITION_FAILED, credsEx.getStatus());

        assertThrows(RecoveryDomainException.class,
                () -> missingCreds.validateSafeEndpoint("http://169.254.169.254/opc/v2/instance/"));
    }

    @Test
    void signsAndExecutesBoundedOciInstancePoolScaleAndBackendDrainWithCompensation(@TempDir Path tempDir) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        String pemHeader = "-----BEGIN " + "PRIVATE KEY-----";
        String pemFooter = "-----END " + "PRIVATE KEY-----";
        String pem = pemHeader + "\n"
                + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded())
                + "\n" + pemFooter + "\n";
        Path execKey = tempDir.resolve("oci_exec.pem");
        Files.writeString(execKey, pem);
        Path execCfg = tempDir.resolve("config");
        Files.writeString(execCfg, """
                [uacrf-exec]
                user=ocid1.user.oc1..execuser
                fingerprint=aa:11:bb:22:cc
                tenancy=ocid1.tenancy.oc1..exectenancy
                region=us-ashburn-1
                key_file=%s
                """.formatted(execKey.toString()));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        OciLiveRecoveryGateway gateway = new OciLiveRecoveryGateway(
                true, "us-ashburn-1", "", "", "", "", "", execCfg.toString(), "uacrf-exec",
                "ocid1.loadbalancer.oc1.iad.lb1", "https://iaas.us-ashburn-1.oci.oraclecloud.com"
        );
        gateway.setRestClientForTesting(builder.build());

        mockServer.expect(requestTo("https://iaas.us-ashburn-1.oci.oraclecloud.com/20160918/instancePools/ocid1.instancepool.oc1.iad.pool123"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andExpect(content().string(containsString("\"size\":2")))
                .andRespond(withSuccess("{\"id\":\"ocid1.instancepool.oc1.iad.pool123\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://iaas.us-ashburn-1.oci.oraclecloud.com/20160918/instancePools/ocid1.instancepool.oc1.iad.pool123"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(content().string(containsString("\"size\":1")))
                .andRespond(withSuccess("{\"id\":\"ocid1.instancepool.oc1.iad.pool123\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://iaas.us-ashburn-1.oci.oraclecloud.com/20170115/loadBalancers/ocid1.loadbalancer.oc1.iad.lb1/backendSets/checkout-bs"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andExpect(content().string(containsString("\"weight\":25")))
                .andExpect(content().string(containsString("\"drain\":true")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        CloudComputeScalingAdapter computeAdapter = new CloudComputeScalingAdapter(null, null, null, gateway);
        var poolAuth = sampleAuth("OCI_INSTANCE_POOL_SCALE", 2, 100);
        var execRes = computeAdapter.execute(poolAuth, "ocid1.instancepool.oc1.iad.pool123", "10", true);
        assertTrue(execRes.summary().contains("[LIVE_OCI_MUTATION]"));
        assertTrue(execRes.summary().contains("size=2"));

        var compRes = computeAdapter.compensate(poolAuth, "ocid1.instancepool.oc1.iad.pool123", "1", true);
        assertTrue(compRes.summary().contains("[LIVE_OCI_COMPENSATED]"));

        CloudTrafficFailoverAdapter trafficAdapter = new CloudTrafficFailoverAdapter(null, null, null, gateway);
        var lbAuth = sampleAuth("OCI_BACKEND_DRAIN", 1, 25);
        var lbRes = trafficAdapter.execute(lbAuth, "urn:uacrf:oci:backendset:checkout-bs", "backend-1", true);
        assertTrue(lbRes.summary().contains("[LIVE_OCI_MUTATION]"));
        assertTrue(lbRes.summary().contains("drain=true"));

        mockServer.verify();
    }
}
