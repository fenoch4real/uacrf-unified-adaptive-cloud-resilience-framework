package io.uacrf.discovery;

import io.uacrf.discovery.api.DiscoveryDtos.TelemetryIngestRequest;
import io.uacrf.discovery.service.DiscoveryIngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest(properties = "uacrf.discovery.forward-downstream=true")
@Testcontainers
class DiscoveryDownstreamForwardingTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private DiscoveryIngestionService service;

    @Test
    void forwardsLiveObservationsToEvidenceServiceWhileExcludingSampleLocal() {
        UUID tId = UUID.fromString("eeee1111-1111-7111-8111-111111111111");
        UUID eId = UUID.fromString("ffff2222-2222-7222-8222-222222222222");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockEvidence = MockRestServiceServer.bindTo(builder).build();
        mockEvidence.expect(requestTo("/v1/evidence/telemetry-batch"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(allOf(
                        containsString("\"subjectCanonicalId\":\"urn:uacrf:svc:checkout-live\""),
                        containsString("\"telemetrySource\":\"LIVE_ADAPTER\""),
                        containsString("\"metricName\":\"http.server.error_rate_pct\"")
                )))
                .andRespond(withSuccess("{\"receivedCount\":1}", MediaType.APPLICATION_JSON));

        service.setEvidenceRestClientForTesting(builder.build());

        var obs = service.ingestObservation(new TelemetryIngestRequest(
                tId, eId, null, "urn:uacrf:svc:checkout-live", "AWS",
                "RUNTIME_METRIC", "http.server.error_rate_pct", 18.4, "%", 5.0,
                "CRITICAL", "LIVE_ADAPTER", Map.of("region", "us-west-2")
        ));
        assertEquals("LIVE_ADAPTER", obs.telemetrySource());

        // SAMPLE_LOCAL must NOT trigger an outbound forward to /v1/evidence/telemetry-batch
        service.ingestObservation(new TelemetryIngestRequest(
                tId, eId, null, "urn:uacrf:svc:checkout-live", "SAMPLE",
                "SYNTHETIC", "sample.fake", 1.0, "%", null,
                "INFO", "SAMPLE_LOCAL", Map.of()
        ));

        mockEvidence.verify();
    }
}
