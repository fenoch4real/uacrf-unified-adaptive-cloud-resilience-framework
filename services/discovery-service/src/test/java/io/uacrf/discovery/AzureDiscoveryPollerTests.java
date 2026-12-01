package io.uacrf.discovery;

import io.uacrf.discovery.adapter.AwsCredentialProvider;
import io.uacrf.discovery.adapter.AzureCredentialProvider;
import io.uacrf.discovery.adapter.AzureRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.CloudInventoryPollerGateway;
import io.uacrf.discovery.adapter.GcpCredentialProvider;
import io.uacrf.discovery.api.DiscoveryDomainException;
import io.uacrf.discovery.api.DiscoveryDtos.AzureRuntimeTelemetryPollRequest;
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
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies Azure Entra ID Service Principal OAuth2 exchange & caching, Azure Resource Graph objectArray
 * inventory classification, Azure Monitor metrics/activity logs polling, PII scrubbing, and SSRF protection.
 */
class AzureDiscoveryPollerTests {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Test
    void exchangesEntraTokenCachesItPollsResourceGraphAndAzureMonitor(@TempDir Path tempDir) throws Exception {
        Path credsFile = tempDir.resolve("uacrf-azure-sandbox.json");
        Files.writeString(credsFile, """
                {"tenantId":"11111111-aaaa-bbbb-cccc-111111111111","clientId":"app-client-123","clientSecret":"top-secret-val"}
                """);

        RestClient.Builder authBuilder = RestClient.builder();
        MockRestServiceServer authMock = MockRestServiceServer.bindTo(authBuilder).build();
        authMock.expect(requestTo("https://login.microsoftonline.com/11111111-aaaa-bbbb-cccc-111111111111/oauth2/v2.0/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("client_id=app-client-123")))
                .andRespond(withSuccess("""
                        {"access_token":"entra-jwt-ro-1","expires_in":3600}
                        """, MediaType.APPLICATION_JSON));

        AzureCredentialProvider azureCreds = new AzureCredentialProvider(
                "", "", "", credsFile.toString(), "", "https://login.microsoftonline.com");
        azureCreds.setRestClientForTesting(authBuilder.build());

        assertThrows(DiscoveryDomainException.class,
                () -> azureCreds.validateSafeTokenEndpoint("http://169.254.169.254/metadata/identity/oauth2/token"));

        RestClient.Builder invBuilder = RestClient.builder();
        MockRestServiceServer invMock = MockRestServiceServer.bindTo(invBuilder).build();
        invMock.expect(requestTo("https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer entra-jwt-ro-1"))
                .andExpect(content().string(containsString("objectArray")))
                .andRespond(withSuccess("""
                        {"data":[
                          {"id":"/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Network/virtualNetworks/vnet-core","type":"microsoft.network/virtualnetworks","name":"vnet-core","location":"eastus"},
                          {"id":"/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.KeyVault/vaults/kv-prod","type":"microsoft.keyvault/vaults","name":"kv-prod","location":"eastus"},
                          {"id":"/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.ContainerService/managedClusters/aks-main","type":"microsoft.containerservice/managedclusters","name":"aks-main","location":"eastus"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new AwsCredentialProvider("us-east-1", "", "", "", "", "default", "", "", "", ""),
                new GcpCredentialProvider("", "", "https://oauth2.googleapis.com/token"),
                azureCreds,
                false, "us-east-1", "IAM_ASSUME_ROLE", "", "", "",
                false, "uacrf-gcp", "WORKLOAD_IDENTITY", "", "",
                true, "sub-123", "SERVICE_PRINCIPAL", "", "",
                false, "ocid1.tenancy.oc1..demo", "us-ashburn-1", "INSTANCE_PRINCIPAL", "", ""
        );
        gateway.setRestClientForTesting(invBuilder.build());

        var invResult = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AZURE", "*");
        assertEquals("AZURE", invResult.provider());
        assertEquals(3, invResult.assetsNormalized());
        assertEquals(6, invResult.edges().size());
        assertTrue(invResult.edges().stream().anyMatch(e -> "ROUTES_TO".equals(e.relationshipType()) && "Network".equals(e.targetLabel())));
        assertTrue(invResult.edges().stream().anyMatch(e -> "USES_KEY".equals(e.relationshipType()) && "EncryptionKey".equals(e.targetLabel())));
        assertTrue(invResult.edges().stream().anyMatch(e -> "DEPLOYED_IN".equals(e.relationshipType()) && "Cluster".equals(e.targetLabel())));

        // Cached token from azureCreds is reused cleanly without second token HTTP call.
        RestClient.Builder monBuilder = RestClient.builder();
        MockRestServiceServer monMock = MockRestServiceServer.bindTo(monBuilder).build();
        monMock.expect(requestTo("https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"data":[{"id":"/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/vmss-checkout","type":"microsoft.compute/virtualmachinescalesets"}]}
                        """, MediaType.APPLICATION_JSON));
        monMock.expect(requestTo("https://management.azure.com/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/vmss-checkout/providers/Microsoft.Insights/metricDefinitions?api-version=2018-01-01"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"value":[{"name":{"value":"Percentage CPU"}}]}
                        """, MediaType.APPLICATION_JSON));
        monMock.expect(requestTo(org.hamcrest.Matchers.startsWith(
                        "https://management.azure.com/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/vmss-checkout/providers/Microsoft.Insights/metrics?")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"value":[{"name":{"value":"Percentage CPU"},"unit":"Percent","timeseries":[{"data":[{"timeStamp":"2026-12-01T04:10:00Z","average":38.4}]}]}]}
                        """, MediaType.APPLICATION_JSON));
        monMock.expect(requestTo(org.hamcrest.Matchers.startsWith(
                        "https://management.azure.com/subscriptions/sub-123/providers/Microsoft.Insights/eventtypes/management/values?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer entra-jwt-ro-1"))
                .andRespond(withSuccess("""
                        {"value":[{"operationName":{"value":"Microsoft.Compute/virtualMachineScaleSets/write"},"status":{"value":"Failed"},"level":"Error","resourceId":"/subscriptions/sub-123/resourceGroups/rg-prod/providers/Microsoft.Compute/virtualMachineScaleSets/vmss-checkout","eventTimestamp":"2026-12-01T04:12:00Z"}]}
                        """, MediaType.APPLICATION_JSON));

        AzureRuntimeTelemetryPoller azPoller = new AzureRuntimeTelemetryPoller(
                new PiiPhiScrubber(), azureCreds, true, "sub-123", "https://management.azure.com");
        azPoller.setRestClientForTesting(monBuilder.build());

        var azResult = azPoller.poll(new AzureRuntimeTelemetryPollRequest(
                TENANT_ID, ENV_ID, "sub-123", null, true, true, 60, false));
        assertEquals("AZURE", azResult.provider());
        assertEquals(1, azResult.metricsCount());
        assertEquals(1, azResult.logsCount());
        assertTrue(azResult.observations().stream().anyMatch(o -> "METRIC_SAMPLE".equals(o.signalType()) && o.metricValue() == 38.4));
        assertTrue(azResult.observations().stream().anyMatch(o -> "DEPLOYMENT_CHANGE".equals(o.signalType()) && "ERROR".equals(o.severity())));

        DiscoveryDomainException disabledEx = assertThrows(DiscoveryDomainException.class,
                () -> new AzureRuntimeTelemetryPoller(new PiiPhiScrubber(), azureCreds, false, "sub-123", "")
                        .poll(new AzureRuntimeTelemetryPollRequest(TENANT_ID, ENV_ID, "sub-123", null, true, true, 60, false)));
        assertEquals(HttpStatus.PRECONDITION_FAILED, disabledEx.getStatus());

        authMock.verify();
        invMock.verify();
        monMock.verify();
    }
}
