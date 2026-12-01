package io.uacrf.recovery;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.adapter.AzureLiveRecoveryGateway;
import io.uacrf.recovery.adapter.CloudComputeScalingAdapter;
import io.uacrf.recovery.adapter.CloudTrafficFailoverAdapter;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies toggle-gated Azure live recovery (VMSS capacity/reimage & Traffic Manager weight updates)
 * using Entra ID OAuth2 credentials, strict NFR-SEC-003 isolation, SSRF guards, and P3 cap enforcement.
 */
class AzureLiveRecoveryGatewayTests {

    private static BoundedRecoveryAuthorization sampleAuth(String actionType, int maxTargets, int maxTrafficPct) {
        return new BoundedRecoveryAuthorization(
                "1.0", UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                actionType, List.of("/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/checkout-vmss"),
                "11111111-1111-7111-8111-111111111111", "22222222-2222-7222-8222-222222222222",
                "rev-sample-001", "sha256:sub", maxTargets, maxTrafficPct, List.of("DELETE_DATA"),
                "val-plan", "comp-plan", "APPROVAL_REQUIRED",
                List.of("33333333-3333-7333-8333-333333333303"),
                "multi-cloud-compute-adapter", UUID.randomUUID().toString(),
                Instant.now(), Instant.now().plus(5, ChronoUnit.MINUTES)
        );
    }

    @Test
    void defaultsToDryRunAndFailsClosedWithoutSeparateAzureExecutionCredentials() {
        AzureLiveRecoveryGateway disabled = new AzureLiveRecoveryGateway(
                false, "sub-123", "rg-prod", "", "", "", "", "",
                "https://login.microsoftonline.com", "https://management.azure.com"
        );
        CloudComputeScalingAdapter adapter = new CloudComputeScalingAdapter(null, null, disabled);
        var auth = sampleAuth("AZURE_VMSS_REIMAGE", 2, 100);

        var dry = adapter.execute(auth, "checkout-vmss", "3", false);
        assertTrue(dry.succeeded());
        assertTrue(dry.summary().startsWith("[DRY_RUN_SIMULATED]"));

        RecoveryDomainException disabledEx = assertThrows(RecoveryDomainException.class,
                () -> disabled.executeAzureMutation(auth, "checkout-vmss", "3"));
        assertEquals("AZURE_LIVE_ADAPTER_DISABLED", disabledEx.getCode());

        AzureLiveRecoveryGateway missingCreds = new AzureLiveRecoveryGateway(
                true, "sub-123", "rg-prod", "", "", "", "", "",
                "https://login.microsoftonline.com", "https://management.azure.com"
        );
        RecoveryDomainException credsEx = assertThrows(RecoveryDomainException.class,
                () -> missingCreds.executeAzureMutation(auth, "checkout-vmss", "3"));
        assertEquals("MISSING_EXECUTION_CREDENTIALS", credsEx.getCode());
        assertEquals(HttpStatus.PRECONDITION_FAILED, credsEx.getStatus());

        assertThrows(RecoveryDomainException.class,
                () -> missingCreds.validateSafeEndpoint("http://169.254.169.254/metadata/instance"));
    }

    @Test
    void exchangesEntraTokenAndExecutesBoundedVmssAndTrafficDrainWithCompensation(@TempDir Path tempDir) throws Exception {
        Path execCredsFile = tempDir.resolve("uacrf-azure-exec.json");
        Files.writeString(execCredsFile, """
                {"tenantId":"11111111-aaaa-bbbb-cccc-222222222222","clientId":"exec-client-123","clientSecret":"exec-secret-val"}
                """);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        AzureLiveRecoveryGateway gateway = new AzureLiveRecoveryGateway(
                true, "sub-123", "rg-prod", "", "", "", execCredsFile.toString(), "",
                "https://login.microsoftonline.com", "https://management.azure.com"
        );
        gateway.setRestClientForTesting(builder.build());

        mockServer.expect(requestTo("https://login.microsoftonline.com/11111111-aaaa-bbbb-cccc-222222222222/oauth2/v2.0/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("client_id=exec-client-123")))
                .andRespond(withSuccess("{\"access_token\":\"entra-exec-token\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://management.azure.com/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/checkout-vmss?api-version=2024-03-01"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer entra-exec-token"))
                .andExpect(content().string(containsString("\"capacity\":2")))
                .andRespond(withSuccess("{\"name\":\"checkout-vmss\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://management.azure.com/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/checkout-vmss?api-version=2024-03-01"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(containsString("\"capacity\":1")))
                .andRespond(withSuccess("{\"name\":\"checkout-vmss\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://management.azure.com/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Network/trafficManagerProfiles/checkout-tm/azureEndpoints/primary?api-version=2022-04-01"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(containsString("\"weight\":25")))
                .andRespond(withSuccess("{\"name\":\"primary\"}", MediaType.APPLICATION_JSON));

        CloudComputeScalingAdapter computeAdapter = new CloudComputeScalingAdapter(null, null, gateway);
        var vmssAuth = sampleAuth("AZURE_VMSS_REIMAGE", 2, 100);
        var execRes = computeAdapter.execute(vmssAuth, "/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/checkout-vmss", "10", true);
        assertTrue(execRes.summary().contains("[LIVE_AZURE_MUTATION]"));
        assertTrue(execRes.summary().contains("capacity=2"));

        var compRes = computeAdapter.compensate(vmssAuth, "checkout-vmss", "1", true);
        assertTrue(compRes.summary().contains("[LIVE_AZURE_COMPENSATED]"));

        CloudTrafficFailoverAdapter trafficAdapter = new CloudTrafficFailoverAdapter(null, null, gateway);
        var trafficAuth = sampleAuth("AZURE_TRAFFIC_DRAIN", 1, 25);
        var trafficRes = trafficAdapter.execute(trafficAuth, "urn:uacrf:azure:tm:checkout-tm", "v42", true);
        assertTrue(trafficRes.summary().contains("[LIVE_AZURE_MUTATION]"));
        assertTrue(trafficRes.summary().contains("weightCap=25%"));

        mockServer.verify();
    }
}
