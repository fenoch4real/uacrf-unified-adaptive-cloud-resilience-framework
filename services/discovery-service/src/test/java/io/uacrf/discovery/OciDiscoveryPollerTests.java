package io.uacrf.discovery;

import io.uacrf.discovery.adapter.AwsCredentialProvider;
import io.uacrf.discovery.adapter.AzureCredentialProvider;
import io.uacrf.discovery.adapter.CloudInventoryPollerGateway;
import io.uacrf.discovery.adapter.GcpCredentialProvider;
import io.uacrf.discovery.adapter.OciCredentialProvider;
import io.uacrf.discovery.adapter.OciRuntimeTelemetryPoller;
import io.uacrf.discovery.api.DiscoveryDomainException;
import io.uacrf.discovery.api.DiscoveryDtos.OciRuntimeTelemetryPollRequest;
import io.uacrf.discovery.service.PiiPhiScrubber;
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
import java.util.Base64;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies native OCI Request Signature v1 signing from ~/.oci/config + PEM, OCI Resource Search normalization,
 * OCI Monitoring metrics & Audit event polling, PII scrubbing, and SSRF host validation.
 */
class OciDiscoveryPollerTests {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Test
    void signsOciSearchMonitoringAndAuditRequestsFromConfigFile(@TempDir Path tempDir) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        String pemHeader = "-----BEGIN " + "PRIVATE KEY-----";
        String pemFooter = "-----END " + "PRIVATE KEY-----";
        String pem = pemHeader + "\n"
                + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded())
                + "\n" + pemFooter + "\n";

        Path keyFile = tempDir.resolve("oci_ro.pem");
        Files.writeString(keyFile, pem);
        Path cfgFile = tempDir.resolve("config");
        Files.writeString(cfgFile, """
                [DEFAULT]
                user=ocid1.user.oc1..rouser
                fingerprint=11:22:33:44:55
                tenancy=ocid1.tenancy.oc1..rotenancy
                region=us-ashburn-1
                key_file=%s
                """.formatted(keyFile.toString()));

        OciCredentialProvider ociCreds = new OciCredentialProvider(
                "", "", "", "", "", cfgFile.toString(), "DEFAULT", "us-ashburn-1", "", "");

        RestClient.Builder invBuilder = RestClient.builder();
        MockRestServiceServer invMock = MockRestServiceServer.bindTo(invBuilder).build();
        invMock.expect(requestTo("https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, containsString("ocid1.tenancy.oc1..rotenancy/ocid1.user.oc1..rouser/11:22:33:44:55")))
                .andExpect(header("x-content-sha256", org.hamcrest.Matchers.not(org.hamcrest.Matchers.blankOrNullString())))
                .andRespond(withSuccess("""
                        {"items":[
                          {"identifier":"ocid1.vcn.oc1.iad.vcn1","resourceType":"Vcn","displayName":"core-vcn","availabilityDomain":"AD-1"},
                          {"identifier":"ocid1.autonomousdatabase.oc1.iad.adb1","resourceType":"AutonomousDatabase","displayName":"orders-adb","availabilityDomain":"AD-1"},
                          {"identifier":"ocid1.bucket.oc1.iad.bkt1","resourceType":"Bucket","displayName":"worm-logs","availabilityDomain":"AD-1"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new AwsCredentialProvider("us-east-1", "", "", "", "", "default", "", "", "", ""),
                new GcpCredentialProvider("", "", "https://oauth2.googleapis.com/token"),
                new AzureCredentialProvider("", "", "", "", "", "https://login.microsoftonline.com"),
                ociCreds,
                false, "us-east-1", "IAM_ASSUME_ROLE", "", "", "",
                false, "uacrf-gcp", "WORKLOAD_IDENTITY", "", "",
                false, "sub-123", "SERVICE_PRINCIPAL", "", "",
                true, "ocid1.tenancy.oc1..rotenancy", "us-ashburn-1", "API_KEY_SIGNATURE", "", ""
        );
        gateway.setRestClientForTesting(invBuilder.build());

        var invResult = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "OCI", "*");
        assertEquals("OCI", invResult.provider());
        assertEquals(3, invResult.assetsNormalized());
        assertEquals(6, invResult.edges().size());
        assertTrue(invResult.edges().stream().anyMatch(e -> "ROUTES_TO".equals(e.relationshipType()) && "Network".equals(e.targetLabel())));
        assertTrue(invResult.edges().stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "Database".equals(e.targetLabel())));
        assertTrue(invResult.edges().stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "DataStore".equals(e.targetLabel())));

        RestClient.Builder telBuilder = RestClient.builder();
        MockRestServiceServer telMock = MockRestServiceServer.bindTo(telBuilder).build();
        telMock.expect(requestTo(startsWith("https://telemetry.us-ashburn-1.oci.oraclecloud.com/20180401/metrics/actions/listMetrics")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andRespond(withSuccess("""
                        [{"namespace":"oci_computeagent","name":"CpuUtilization"}]
                        """, MediaType.APPLICATION_JSON));
        telMock.expect(requestTo(startsWith("https://telemetry.us-ashburn-1.oci.oraclecloud.com/20180401/metrics/actions/summarizeMetricsData")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andRespond(withSuccess("""
                        [{"namespace":"oci_computeagent","name":"CpuUtilization","aggregatedDatapoints":[{"timestamp":"2026-12-01T05:45:00Z","value":27.3}]}]
                        """, MediaType.APPLICATION_JSON));
        telMock.expect(requestTo(startsWith("https://audit.us-ashburn-1.oci.oraclecloud.com/20190901/auditEvents")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith("Signature version=\"1\",headers=")))
                .andRespond(withSuccess("""
                        [{"eventType":"com.oraclecloud.computeapi.TerminateInstance","eventTime":"2026-12-01T05:44:00Z","data":{"resourceName":"web-node-1 for ops@example.com","response":{"status":403}}}]
                        """, MediaType.APPLICATION_JSON));

        OciRuntimeTelemetryPoller poller = new OciRuntimeTelemetryPoller(
                new PiiPhiScrubber(), ociCreds, true, "us-ashburn-1", "ocid1.tenancy.oc1..rotenancy", "",
                "https://telemetry.us-ashburn-1.oci.oraclecloud.com", "https://audit.us-ashburn-1.oci.oraclecloud.com");
        poller.setRestClientForTesting(telBuilder.build());

        assertThrows(DiscoveryDomainException.class,
                () -> poller.validateSafeHost("http://169.254.169.254/opc/v2/instance/"));

        var telResult = poller.poll(new OciRuntimeTelemetryPollRequest(
                TENANT_ID, ENV_ID, "us-ashburn-1", null, true, true, 60, false));
        assertEquals("OCI", telResult.provider());
        assertEquals(1, telResult.metricsCount());
        assertEquals(1, telResult.logsCount());
        assertTrue(telResult.observations().stream().anyMatch(o -> "METRIC_SAMPLE".equals(o.signalType()) && o.metricValue() == 27.3));
        assertTrue(telResult.observations().stream().anyMatch(o -> "DEPLOYMENT_CHANGE".equals(o.signalType())
                && "WARN".equals(o.severity())
                && !o.rawReference().contains("ops@example.com")));

        DiscoveryDomainException disabledEx = assertThrows(DiscoveryDomainException.class,
                () -> new OciRuntimeTelemetryPoller(new PiiPhiScrubber(), ociCreds, false, "us-ashburn-1", "", "", "", "")
                        .poll(new OciRuntimeTelemetryPollRequest(TENANT_ID, ENV_ID, "us-ashburn-1", null, true, true, 60, false)));
        assertEquals(HttpStatus.PRECONDITION_FAILED, disabledEx.getStatus());

        invMock.verify();
        telMock.verify();
    }
}
