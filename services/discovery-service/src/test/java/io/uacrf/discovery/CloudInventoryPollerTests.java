package io.uacrf.discovery;

import io.uacrf.discovery.adapter.AwsCredentialProvider;
import io.uacrf.discovery.adapter.AwsRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.AzureCredentialProvider;
import io.uacrf.discovery.adapter.CloudInventoryPollerGateway;
import io.uacrf.discovery.adapter.GcpCredentialProvider;
import io.uacrf.discovery.adapter.GcpRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.OciCredentialProvider;
import io.uacrf.discovery.api.DiscoveryDomainException;
import io.uacrf.discovery.api.DiscoveryDtos.AwsRuntimeTelemetryPollRequest;
import io.uacrf.discovery.api.DiscoveryDtos.CloudScopeOverride;
import io.uacrf.discovery.api.DiscoveryDtos.GcpRuntimeTelemetryPollRequest;
import io.uacrf.discovery.api.DiscoveryDtos.RawCloudAssetRecord;
import io.uacrf.discovery.service.PiiPhiScrubber;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Verifies multi-cloud catalog & inventory polling contracts, SSRF blocks, fail-closed disabled standby,
 * GCP ADC/Service-Account OAuth2 exchanges, and AWS / GCP / Azure / OCI wire-payload parsing without live cloud credentials.
 */
class CloudInventoryPollerTests {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    private CloudInventoryPollerGateway buildStandbyGateway() {
        return new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new GcpCredentialProvider("", "", "https://oauth2.googleapis.com/token"),
                false, "us-east-1", "IAM_ASSUME_ROLE", "", "", "",
                false, "uacrf-gcp", "WORKLOAD_IDENTITY", "", "",
                false, "uacrf-az", "MANAGED_IDENTITY", "", "",
                false, "ocid1.tenancy.oc1..demo", "us-ashburn-1", "INSTANCE_PRINCIPAL", "", ""
        );
    }

    @Test
    void listsAllFourProvidersInStandbyAndAllTwentyResourceFamilies() {
        CloudInventoryPollerGateway gateway = buildStandbyGateway();
        var profiles = gateway.listProfiles();
        assertEquals(4, profiles.size());
        assertTrue(profiles.stream().noneMatch(p -> p.enabled()));

        var families = gateway.listResourceFamilies();
        assertEquals(20, families.size());
        assertTrue(families.stream().anyMatch(f -> "INF-CMP".equals(f.ruleFamily()) && "ComputeNode".equals(f.canonicalNodeLabel())));
        assertTrue(families.stream().anyMatch(f -> "AI-MODEL".equals(f.ruleFamily()) && "ModelEndpoint".equals(f.canonicalNodeLabel())));
    }

    @Test
    void failsClosedWhenAdapterDisabledOrCredentialsMissingAndBlocksSsrfHosts() {
        CloudInventoryPollerGateway gateway = buildStandbyGateway();

        DiscoveryDomainException disabledEx = assertThrows(DiscoveryDomainException.class,
                () -> gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*"));
        assertEquals("PROVIDER_ADAPTER_DISABLED", disabledEx.getCode());
        assertEquals(HttpStatus.PRECONDITION_FAILED, disabledEx.getStatus());

        DiscoveryDomainException ssrfEx = assertThrows(DiscoveryDomainException.class,
                () -> gateway.validateSafeEndpoint("http://169.254.169.254/latest/meta-data/"));
        assertEquals("SSRF_EGRESS_BLOCKED", ssrfEx.getCode());
        assertEquals(HttpStatus.FORBIDDEN, ssrfEx.getStatus());

        DiscoveryDomainException gcpSsrf = assertThrows(DiscoveryDomainException.class,
                () -> gateway.validateSafeEndpoint("http://metadata.google.internal/computeMetadata/v1/"));
        assertEquals("SSRF_EGRESS_BLOCKED", gcpSsrf.getCode());
    }

    @Test
    void pollsAndNormalizesMockedAwsGcpAzureAndOciApiResponsesWithoutLiveCredentials() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new GcpCredentialProvider("mock-gcp-token", "", "https://oauth2.googleapis.com/token"),
                true, "us-east-1", "IAM_ASSUME_ROLE", "arn:aws:iam::123456789012:role/uacrf-ro",
                "https://resource-explorer-2.us-east-1.amazonaws.com/Search", "mock-aws-token",
                true, "uacrf-prod", "WORKLOAD_IDENTITY",
                "https://cloudasset.googleapis.com/v1/projects/uacrf-prod:searchAllResources", "mock-gcp-token",
                true, "sub-123", "MANAGED_IDENTITY",
                "https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01", "mock-azure-token",
                true, "ocid1.tenancy.oc1..demo", "us-ashburn-1", "INSTANCE_PRINCIPAL",
                "https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources", "mock-oci-token"
        );
        gateway.setRestClientForTesting(builder.build());

        mockServer.expect(requestTo("https://resource-explorer-2.us-east-1.amazonaws.com/Search"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"Resources":[{"Arn":"arn:aws:eks:us-east-1:123:cluster/payments-eks","ResourceType":"AWS::EKS::Cluster","Region":"us-east-1"}]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://cloudasset.googleapis.com/v1/projects/uacrf-prod:searchAllResources"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"results":[{"name":"//container.googleapis.com/projects/uacrf-prod/locations/us-central1/clusters/gke-checkout","assetType":"container.googleapis.com/Cluster","location":"us-central1","displayName":"gke-checkout"}]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"data":[{"id":"/subscriptions/sub-1/resourceGroups/rg/providers/Microsoft.DocumentDB/databaseAccounts/cosmos-orders","type":"Microsoft.DocumentDB/databaseAccounts","name":"cosmos-orders","location":"eastus"}]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"items":[{"identifier":"ocid1.autonomousdatabase.oc1.us-ashburn-1.demo","resourceType":"oci:database:autonomousdatabase","displayName":"ledger-adb","availabilityDomain":"AD-1"}]}
                        """, MediaType.APPLICATION_JSON));

        var aws = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*");
        assertEquals(1, aws.assetsNormalized());
        assertEquals(1, aws.computePlacements().size());
        assertEquals("EKS", aws.computePlacements().getFirst().runtimeKind());
        assertEquals("Cluster", aws.edges().getFirst().targetLabel());

        var gcp = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "GCP", "*");
        assertEquals(1, gcp.assetsNormalized());
        assertEquals("GKE", gcp.computePlacements().getFirst().runtimeKind());

        var azure = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AZURE", "*");
        assertEquals("Database", azure.edges().getFirst().targetLabel());

        var oci = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "OCI", "*");
        assertTrue(oci.aliases().getFirst().sourceSystem().contains("OCI"));
        assertTrue(oci.aliases().getFirst().providerResourceId().contains("us-ashburn-1"));
        assertEquals("Database", oci.edges().getFirst().targetLabel());

        mockServer.verify();
    }

    @Test
    void normalizesMixedMultiCloudComputeStorageAndAiAssetsWithPiiScrubbing() {
        CloudInventoryPollerGateway gateway = buildStandbyGateway();
        var batch = gateway.normalizeBatch(TENANT_ID, ENV_ID, "AWS", "MOCKED_FIXTURE", List.of(
                new RawCloudAssetRecord("arn:aws:autoscaling:us-east-1:111:autoScalingGroup/checkout-asg-alice@example.com",
                        "AWS::EC2::AutoScalingGroup", "checkout-asg", "urn:uacrf:svc:checkout",
                        "us-east-1", "us-east-1a", "fd-aws-us-east-1", "ASG", 2, 12, 4, Map.of()),
                new RawCloudAssetRecord("arn:aws:sagemaker:us-east-1:111:endpoint/fraud-v17",
                        "AWS::SageMaker::Endpoint", "fraud-v17", "urn:uacrf:svc:payment",
                        "us-east-1", "us-east-1b", "fd-aws-us-east-1", null, null, null, null, Map.of())
        ));
        assertEquals(2, batch.assetsNormalized());
        assertEquals(4, batch.edges().size());
        assertEquals(1, batch.computePlacements().size());
        assertTrue(batch.aliases().stream().noneMatch(a -> a.providerResourceId().contains("alice@example.com")));

        var gcpIamAndBilling = gateway.normalizeBatch(TENANT_ID, ENV_ID, "GCP", "CLOUD_ASSET_FIXTURE", List.of(
                new RawCloudAssetRecord("//cloudbilling.googleapis.com/projects/uacrf-sandbox-123/billingInfo",
                        "cloudbilling.googleapis.com/ProjectBillingInfo", "billingInfo", null,
                        "global", null, null, null, null, null, null, Map.of()),
                new RawCloudAssetRecord("//iam.googleapis.com/projects/uacrf-sandbox-123/serviceAccounts/123",
                        "iam.googleapis.com/ServiceAccount", "uacrf-discovery-ro", null,
                        "global", null, null, null, null, null, null, Map.of())
        ));
        assertEquals("CloudResource", gcpIamAndBilling.edges().get(0).targetLabel());
        assertEquals("Identity", gcpIamAndBilling.edges().get(2).targetLabel());
    }

    @Test
    void exchangesAuthorizedUserAdcAndServiceAccountJwtForGcpAccessTokens(@TempDir Path tempDir) throws Exception {
        // 1. Authorized User ADC refresh flow (gcloud auth application-default login output format)
        Path adcFile = tempDir.resolve("adc_user.json");
        Files.writeString(adcFile, """
                {"type":"authorized_user","client_id":"cid-1","client_secret":"csec-1","refresh_token":"rtok-1"}
                """);
        RestClient.Builder adcBuilder = RestClient.builder();
        MockRestServiceServer adcMock = MockRestServiceServer.bindTo(adcBuilder).build();
        adcMock.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ya29.adc-refreshed-token\"}", MediaType.APPLICATION_JSON));

        GcpCredentialProvider userAdc = new GcpCredentialProvider("", adcFile.toString(), "https://oauth2.googleapis.com/token");
        userAdc.setRestClientForTesting(adcBuilder.build());
        assertEquals("ya29.adc-refreshed-token", userAdc.resolveAccessToken());
        adcMock.verify();

        // 2. Service Account JWT assertion flow
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        Path saFile = tempDir.resolve("sa_key.json");
        Files.writeString(saFile, "{\"type\":\"service_account\",\"client_email\":\"uacrf-discovery-ro@sandbox.iam.gserviceaccount.com\","
                + "\"private_key\":\"" + pem.replace("\n", "\\n") + "\",\"token_uri\":\"https://oauth2.googleapis.com/token\"}");

        RestClient.Builder saBuilder = RestClient.builder();
        MockRestServiceServer saMock = MockRestServiceServer.bindTo(saBuilder).build();
        saMock.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ya29.sa-jwt-token\"}", MediaType.APPLICATION_JSON));

        GcpCredentialProvider saCreds = new GcpCredentialProvider("", saFile.toString(), "https://oauth2.googleapis.com/token");
        saCreds.setRestClientForTesting(saBuilder.build());
        assertEquals("ya29.sa-jwt-token", saCreds.resolveAccessToken());
        saMock.verify();
    }

    @Test
    void pollsMockedGcpMonitoringMetricsAndCloudLoggingAuditEntriesWithPiiScrubbing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        GcpRuntimeTelemetryPoller poller = new GcpRuntimeTelemetryPoller(
                new PiiPhiScrubber(),
                new GcpCredentialProvider("mock-gcp-token", "", "https://oauth2.googleapis.com/token"),
                true, "uacrf-sandbox-123",
                "https://monitoring.googleapis.com",
                "https://logging.googleapis.com"
        );
        poller.setRestClientForTesting(builder.build());

        mockServer.expect(requestTo(org.hamcrest.Matchers.startsWith(
                        "https://monitoring.googleapis.com/v3/projects/uacrf-sandbox-123/timeSeries")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"timeSeries":[{"metric":{"type":"storage.googleapis.com/storage/total_bytes"},"resource":{"type":"gcs_bucket","labels":{"bucket_name":"sample_gcp_bucket_uacrf"}},"unit":"By","points":[{"interval":{"endTime":"2026-11-28T04:00:00Z"},"value":{"doubleValue":1024.0}}]}]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://logging.googleapis.com/v2/entries:list"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"entries":[{"logName":"projects/uacrf-sandbox-123/logs/cloudaudit.googleapis.com%2Factivity","severity":"NOTICE","timestamp":"2026-11-28T04:01:00Z","resource":{"type":"gcs_bucket"},"protoPayload":{"methodName":"storage.buckets.create","serviceName":"storage.googleapis.com"}}]}
                        """, MediaType.APPLICATION_JSON));

        var result = poller.poll(new GcpRuntimeTelemetryPollRequest(
                TENANT_ID, ENV_ID, "uacrf-sandbox-123", "metric.type = \"storage.googleapis.com/storage/total_bytes\"",
                true, true, 60, false));
        assertEquals("GCP", result.provider());
        assertEquals(1, result.metricsCount());
        assertEquals(1, result.logsCount());
        assertEquals(2, result.observations().size());
        assertTrue(result.observations().stream().anyMatch(o -> "STORAGE_METRIC".equals(o.signalType()) && o.metricValue() == 1024.0));
        assertTrue(result.observations().stream().anyMatch(o -> "DEPLOYMENT_CHANGE".equals(o.signalType())));
        mockServer.verify();
    }

    @Test
    void signsAwsResourceExplorerStsAssumeRoleAndCloudWatchRequestsViaSigV4() {
        RestClient.Builder stsBuilder = RestClient.builder();
        MockRestServiceServer stsMock = MockRestServiceServer.bindTo(stsBuilder).build();
        stsMock.expect(requestTo("https://sts.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        org.springframework.http.HttpHeaders.AUTHORIZATION,
                        org.hamcrest.Matchers.startsWith("AWS4-HMAC-SHA256 Credential=AKIA_BASE/")))
                .andRespond(withSuccess("""
                        <AssumeRoleResponse><AssumeRoleResult><Credentials>
                          <AccessKeyId>ASIA_TEMP_KEY</AccessKeyId>
                          <SecretAccessKey>TEMP_SECRET_KEY</SecretAccessKey>
                          <SessionToken>TEMP_SESSION_TOKEN</SessionToken>
                        </Credentials></AssumeRoleResult></AssumeRoleResponse>
                        """, MediaType.APPLICATION_XML));

        AwsCredentialProvider awsCreds = new AwsCredentialProvider(
                "us-east-1", "AKIA_BASE", "SECRET_BASE", "", "", "default",
                "arn:aws:iam::123456789012:role/uacrf-discovery-ro", "uacrf-ext-1",
                "https://sts.us-east-1.amazonaws.com/", "");
        awsCreds.setRestClientForTesting(stsBuilder.build());

        RestClient.Builder invBuilder = RestClient.builder();
        MockRestServiceServer invMock = MockRestServiceServer.bindTo(invBuilder).build();
        invMock.expect(requestTo("https://resource-explorer-2.us-east-1.amazonaws.com/Search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        org.springframework.http.HttpHeaders.AUTHORIZATION,
                        org.hamcrest.Matchers.startsWith("AWS4-HMAC-SHA256 Credential=ASIA_TEMP_KEY/")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "x-amz-security-token", "TEMP_SESSION_TOKEN"))
                .andRespond(withSuccess("""
                        {"Resources":[
                          {"Arn":"arn:aws:ecs:us-east-1:123456789012:service/checkout-prod","ResourceType":"aws::ecs::service","Region":"us-east-1","OwningAccountId":"123456789012"},
                          {"Arn":"arn:aws:ec2:us-east-1:123456789012:subnet/subnet-012345","ResourceType":"ec2:subnet","Region":"us-east-1","OwningAccountId":"123456789012"},
                          {"Arn":"arn:aws:memorydb:us-east-1:123456789012:user/app-user","ResourceType":"memorydb:user","Region":"us-east-1","OwningAccountId":"123456789012"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                awsCreds,
                new GcpCredentialProvider("", "", "https://oauth2.googleapis.com/token"),
                true, "us-east-1", "IAM_ASSUME_ROLE", "arn:aws:iam::123456789012:role/uacrf-discovery-ro", "", "",
                false, "uacrf-gcp", "WORKLOAD_IDENTITY", "", "",
                false, "uacrf-az", "MANAGED_IDENTITY", "", "",
                false, "ocid1.tenancy.oc1..demo", "us-ashburn-1", "INSTANCE_PRINCIPAL", "", ""
        );
        gateway.setRestClientForTesting(invBuilder.build());

        var invResult = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*");
        assertEquals("AWS", invResult.provider());
        assertEquals(3, invResult.assetsNormalized());
        assertEquals(6, invResult.edges().size());
        assertTrue(invResult.edges().stream().anyMatch(e -> "ROUTES_TO".equals(e.relationshipType()) && "Network".equals(e.targetLabel())));
        assertTrue(invResult.edges().stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "Database".equals(e.targetLabel())));

        RestClient.Builder cwBuilder = RestClient.builder();
        MockRestServiceServer cwMock = MockRestServiceServer.bindTo(cwBuilder).build();
        cwMock.expect(requestTo("https://monitoring.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(
                        org.hamcrest.Matchers.containsString("Action=ListMetrics")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        org.springframework.http.HttpHeaders.AUTHORIZATION,
                        org.hamcrest.Matchers.startsWith("AWS4-HMAC-SHA256 Credential=ASIA_TEMP_KEY/")))
                .andRespond(withSuccess("""
                        {"ListMetricsResponse":{"ListMetricsResult":{"Metrics":[{"Namespace":"AWS/ECS","MetricName":"CPUUtilization","Dimensions":[{"Name":"ServiceName","Value":"checkout-prod"}]}]}}}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://monitoring.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(
                        org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("Action=GetMetricData"),
                                org.hamcrest.Matchers.containsString("Dimensions.member.1.Name=ServiceName"))))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        org.springframework.http.HttpHeaders.AUTHORIZATION,
                        org.hamcrest.Matchers.startsWith("AWS4-HMAC-SHA256 Credential=ASIA_TEMP_KEY/")))
                .andRespond(withSuccess("""
                        {"MetricDataResults":[{"Id":"q1","Label":"AWS/ECS CPUUtilization","Timestamps":[1764309600],"Values":[42.5]}]}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://logs.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "X-Amz-Target", "Logs_20140328.FilterLogEvents"))
                .andRespond(withSuccess("""
                        {"events":[{"logStreamName":"ecs/checkout/abc","timestamp":1764309600000,"message":"ERROR Bearer secret123 timeout for ops@example.com"}]}
                        """, MediaType.APPLICATION_JSON));

        // Second call with blank logGroupName discovers log groups via DescribeLogGroups first.
        cwMock.expect(requestTo("https://monitoring.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(
                        org.hamcrest.Matchers.containsString("Action=ListMetrics")))
                .andRespond(withSuccess("""
                        {"ListMetricsResponse":{"ListMetricsResult":{"Metrics":[{"Namespace":"AWS/Usage","MetricName":"CallCount","Dimensions":[{"Name":"Service","Value":"HealthLake"}]}]}}}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://monitoring.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(
                        org.hamcrest.Matchers.containsString("Action=GetMetricData")))
                .andRespond(withSuccess("""
                        {"MetricDataResults":[{"Id":"q1","Label":"AWS/Usage CallCount","Values":[]}]}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://monitoring.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(
                        org.hamcrest.Matchers.containsString("Period=86400")))
                .andRespond(withSuccess("""
                        {"MetricDataResults":[{"Id":"q1","Label":"AWS/Usage CallCount","Timestamps":[1764223200],"Values":[12.0]}]}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://logs.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "X-Amz-Target", "Logs_20140328.DescribeLogGroups"))
                .andRespond(withSuccess("""
                        {"logGroups":[{"logGroupName":"/aws/sagemaker/studio","storedBytes":194824}]}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://logs.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "X-Amz-Target", "Logs_20140328.FilterLogEvents"))
                .andRespond(withSuccess("""
                        {"events":[]}
                        """, MediaType.APPLICATION_JSON));
        cwMock.expect(requestTo("https://logs.us-east-1.amazonaws.com/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                        "X-Amz-Target", "Logs_20140328.FilterLogEvents"))
                .andRespond(withSuccess("""
                        {"events":[{"logStreamName":"studio/session-1","timestamp":1758782807186,"message":"INFO SageMaker studio kernel ready"}]}
                        """, MediaType.APPLICATION_JSON));

        AwsRuntimeTelemetryPoller cwPoller = new AwsRuntimeTelemetryPoller(
                new PiiPhiScrubber(), awsCreds, true, "us-east-1",
                "https://monitoring.us-east-1.amazonaws.com", "https://logs.us-east-1.amazonaws.com");
        cwPoller.setRestClientForTesting(cwBuilder.build());

        var cwResult = cwPoller.poll(new AwsRuntimeTelemetryPollRequest(
                TENANT_ID, ENV_ID, "us-east-1", "/aws/ecs/checkout", true, true, 60, false));
        assertEquals("AWS", cwResult.provider());
        assertEquals(1, cwResult.metricsCount());
        assertEquals(1, cwResult.logsCount());
        assertTrue(cwResult.observations().stream().anyMatch(o -> "LOG_SIGNAL".equals(o.signalType())
                && o.metricName().startsWith("cloudwatch-logs://us-east-1/")
                && !o.rawReference().contains("ops@example.com")));

        var autoResult = cwPoller.poll(new AwsRuntimeTelemetryPollRequest(
                TENANT_ID, ENV_ID, "us-east-1", null, true, true, 60, false));
        assertEquals(1, autoResult.metricsCount());
        assertEquals(1, autoResult.logsCount());
        assertTrue(autoResult.observations().stream().anyMatch(o -> "METRIC_SAMPLE".equals(o.signalType()) && o.metricValue() == 12.0));
        assertTrue(autoResult.observations().stream().anyMatch(o -> "LOG_SIGNAL".equals(o.signalType())
                && o.metricName().contains("studio/session-1")));

        stsMock.verify();
        invMock.verify();
        cwMock.verify();
    }

    @Test
    void groupsMicroserviceComputeStorageAndDbByCloudTagsAndPrioritizesS02Aliases() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new GcpCredentialProvider("mock-gcp-token", "", "https://oauth2.googleapis.com/token"),
                true, "us-east-1", "IAM_ASSUME_ROLE", "",
                "https://resource-explorer-2.us-east-1.amazonaws.com/Search", "mock-aws-token",
                true, "uacrf-prod", "WORKLOAD_IDENTITY",
                "https://cloudasset.googleapis.com/v1/projects/uacrf-prod:searchAllResources", "mock-gcp-token",
                true, "sub-123", "MANAGED_IDENTITY",
                "https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01", "mock-azure-token",
                true, "ocid1.tenancy.oc1..demo", "us-ashburn-1", "INSTANCE_PRINCIPAL",
                "https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources", "mock-oci-token"
        );
        gateway.setRestClientForTesting(builder.build());

        mockServer.expect(requestTo("https://resource-explorer-2.us-east-1.amazonaws.com/Search"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"Resources":[
                          {"Arn":"arn:aws:ecs:us-east-1:123:service/orders-ecs","ResourceType":"AWS::ECS::Service","Region":"us-east-1","Properties":[{"Name":"Tags","Data":[{"Key":"uacrf:service","Value":"orders-api"}]}]},
                          {"Arn":"arn:aws:s3:::orders-media-bucket","ResourceType":"AWS::S3::Bucket","Region":"us-east-1","Tags":{"service":"orders-api"}}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://cloudasset.googleapis.com/v1/projects/uacrf-prod:searchAllResources"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"results":[
                          {"name":"//run.googleapis.com/projects/uacrf-prod/locations/us-central1/services/orders-run","assetType":"run.googleapis.com/Service","location":"us-central1","displayName":"orders-run","labels":{"uacrf_service":"orders-api"}},
                          {"name":"//sqladmin.googleapis.com/projects/uacrf-prod/instances/orders-sql","assetType":"sqladmin.googleapis.com/Instance","location":"us-central1","displayName":"orders-sql","labels":{"service":"ops@example.com"}}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"data":[
                          {"id":"/subscriptions/sub-1/resourceGroups/orders-rg/providers/Microsoft.Web/sites/orders-fn","type":"Microsoft.Web/sites","name":"orders-fn","location":"eastus","resourceGroup":"orders-rg","tags":{"app":"orders-api"}},
                          {"id":"/subscriptions/sub-1/resourceGroups/orders-rg/providers/Microsoft.Storage/storageAccounts/ordersblob","type":"Microsoft.Storage/storageAccounts","name":"ordersblob","location":"eastus","resourceGroup":"orders-rg"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"items":[
                          {"identifier":"ocid1.instancepool.oc1.us-ashburn-1.pool1","resourceType":"InstancePool","displayName":"orders-pool","availabilityDomain":"AD-1","freeformTags":{"uacrf:service":"orders-api"},"definedTags":{"Oracle-Tags":{"CreatedBy":"admin@example.com"}}},
                          {"identifier":"ocid1.bucket.oc1.us-ashburn-1.bkt1","resourceType":"Bucket","displayName":"orders-bkt","availabilityDomain":"AD-1","definedTags":{"Operations":{"application":"orders-api"}}}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        var aws = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*");
        assertEquals(2, aws.assetsNormalized());
        assertTrue(aws.edges().stream().anyMatch(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId())
                && "RUNS_ON".equals(e.relationshipType()) && "CONFIRMED".equals(e.edgeState())));
        assertTrue(aws.edges().stream().anyMatch(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId())
                && "READS_FROM".equals(e.relationshipType()) && "DataStore".equals(e.targetLabel())));
        assertEquals(0.90, aws.aliases().getFirst().confidence());

        var gcp = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "GCP", "*");
        assertTrue(gcp.edges().stream().anyMatch(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId())
                && "ApplicationComponent".equals(e.targetLabel()) && "CONFIRMED".equals(e.edgeState())));
        // PII-scrubbed tag value must not produce a service binding; asset stays UNCERTAIN fallback.
        assertTrue(gcp.edges().stream().anyMatch(e -> "Database".equals(e.targetLabel())
                && "urn:uacrf:svc:orders-sql".equals(e.sourceCanonicalId()) && "UNCERTAIN".equals(e.edgeState())));

        // S02 provider_resource_alias overrides untagged Azure storage account cleanly with confidence 1.0.
        Map<String, String> knownAliases = Map.of(
                "AZURE|/subscriptions/sub-1/resourceGroups/orders-rg/providers/Microsoft.Storage/storageAccounts/ordersblob",
                "urn:uacrf:svc:orders-api"
        );
        var azure = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AZURE", "*", knownAliases);
        assertEquals(2, azure.edges().stream()
                .filter(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId()) && "CONFIRMED".equals(e.edgeState()))
                .count());
        assertTrue(azure.edges().stream().anyMatch(e -> "DataStore".equals(e.targetLabel()) && e.ownerConfirmed()));
        assertTrue(azure.aliases().stream().anyMatch(a -> "urn:uacrf:svc:orders-api".equals(a.serviceCanonicalId()) && a.confidence() == 1.0));

        var oci = gateway.pollAndNormalize(TENANT_ID, ENV_ID, "OCI", "*");
        assertEquals(2, oci.edges().stream()
                .filter(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId()) && "CONFIRMED".equals(e.edgeState()))
                .count());
        assertTrue(oci.edges().stream().anyMatch(e -> "RUNS_ON".equals(e.relationshipType()) && "ComputeNode".equals(e.targetLabel())));
        assertTrue(oci.edges().stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "DataStore".equals(e.targetLabel())));

        mockServer.verify();
    }

    @Test
    void resolvesMultiAccountAndMultiRegionScopesAcrossAllFourClouds() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();

        mockServer.expect(requestTo("https://resource-explorer-2.us-west-2.amazonaws.com/Search"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"Resources\":[]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://resource-explorer-2.eu-central-1.amazonaws.com/Search"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"Resources\":[]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://cloudasset.googleapis.com/v1/projects/payments-prod-gcp:searchAllResources"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://cloudasset.googleapis.com/v1/folders/998877:searchAllResources"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("\"subscriptions\":[\"sub-alpha-001\",\"sub-beta-002\"]")))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://query.eu-frankfurt-1.oci.oraclecloud.com/20180409/resources"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("where compartmentId = 'ocid1.compartment.oc1..comp1'")))
                .andRespond(withSuccess("{\"items\":[]}", MediaType.APPLICATION_JSON));

        CloudInventoryPollerGateway gateway = new CloudInventoryPollerGateway(
                new PiiPhiScrubber(),
                new AwsCredentialProvider("us-east-1", "", "", "", "", "default", "", "", "", "aws-tok"),
                new GcpCredentialProvider("", "", "https://oauth2.googleapis.com/token"),
                new AzureCredentialProvider("", "", "", "", "az-tok", ""),
                new OciCredentialProvider("ocid1.tenancy.oc1..root", "", "", "", "", "", "DEFAULT", "us-ashburn-1", "", "oci-tok"),
                true, "us-east-1", "IAM_ASSUME_ROLE", "", "", "aws-tok",
                true, "uacrf-default-gcp", "WORKLOAD_IDENTITY", "", "gcp-tok",
                true, "sub-default", "MANAGED_IDENTITY", "", "az-tok",
                true, "ocid1.tenancy.oc1..root", "us-ashburn-1", "API_KEY_SIGNATURE", "", "oci-tok"
        );
        gateway.setRestClientForTesting(builder.build());

        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*", Map.of(),
                new CloudScopeOverride("111122223333", null, null, null, "us-west-2")).assetsNormalized());
        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AWS", "*", Map.of(),
                new CloudScopeOverride("444455556666", null, null, null, "eu-central-1")).assetsNormalized());
        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "GCP", "*", Map.of(),
                new CloudScopeOverride("payments-prod-gcp", null, null, null, null)).assetsNormalized());
        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "GCP", "*", Map.of(),
                new CloudScopeOverride(null, "folders/998877", null, null, null)).assetsNormalized());
        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "AZURE", "*", Map.of(),
                new CloudScopeOverride("sub-alpha-001,sub-beta-002", null, null, null, null)).assetsNormalized());
        assertEquals(0, gateway.pollAndNormalize(TENANT_ID, ENV_ID, "OCI", "*", Map.of(),
                new CloudScopeOverride("ocid1.tenancy.oc1..sec", "ocid1.compartment.oc1..comp1", null, null, "eu-frankfurt-1")).assetsNormalized());

        mockServer.verify();
    }
}
