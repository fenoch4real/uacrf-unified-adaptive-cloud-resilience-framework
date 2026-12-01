package io.uacrf.recovery;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.adapter.KubernetesLocalRollbackAdapter;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class KubernetesLiveRollbackAdapterTests {

    private BoundedRecoveryAuthorization sampleAuth(String target) {
        return new BoundedRecoveryAuthorization(
                "1.0",
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                "K8S_ROLLBACK_DEPLOYMENT",
                List.of(target),
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                "rev-k8s-01",
                "digest-1",
                1,
                100,
                List.of("DELETE_DATA"),
                "val-plan-e2e",
                "comp-v43",
                "APPROVED",
                List.of("approver-1"),
                "k8s-rollback-adapter",
                "nonce-k8s-1",
                Instant.now(),
                Instant.now().plusSeconds(300)
        );
    }

    @Test
    void failsClosedWhenDisabledOrTargetOutOfBoundsAndDispatchesStrategicPatchWhenLiveEnabled() {
        var auth = sampleAuth("urn:uacrf:svc:checkout");

        KubernetesLocalRollbackAdapter disabled = new KubernetesLocalRollbackAdapter();
        var dryOutcome = disabled.execute(auth, "urn:uacrf:svc:checkout", "v42", false);
        assertTrue(dryOutcome.succeeded());
        assertTrue(dryOutcome.summary().startsWith("[DRY_RUN_SIMULATED]"));

        RecoveryDomainException disabledEx = assertThrows(RecoveryDomainException.class,
                () -> disabled.execute(auth, "urn:uacrf:svc:checkout", "v42", true));
        assertEquals("K8S_LIVE_ADAPTER_DISABLED", disabledEx.getCode());

        KubernetesLocalRollbackAdapter live = new KubernetesLocalRollbackAdapter(
                true, "https://k8s-cluster.example.internal:6443", "prod-checkout", "k8s-sa-token", "");

        RecoveryDomainException boundsEx = assertThrows(RecoveryDomainException.class,
                () -> live.execute(auth, "urn:uacrf:svc:unauthorized-db", "v42", true));
        assertEquals("P3_TARGET_OUT_OF_BOUNDS", boundsEx.getCode());

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo("https://k8s-cluster.example.internal:6443/apis/apps/v1/namespaces/prod-checkout/deployments/checkout"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(header("Authorization", "Bearer k8s-sa-token"))
                .andExpect(content().string(allOf(
                        containsString("uacrf.io/target-version"),
                        containsString("v42"),
                        containsString("\"uacrf.io/compensated\":\"false\"")
                )))
                .andRespond(withSuccess("{\"kind\":\"Deployment\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://k8s-cluster.example.internal:6443/apis/apps/v1/namespaces/prod-checkout/deployments/checkout"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(allOf(
                        containsString("\"uacrf.io/target-version\":\"v43\""),
                        containsString("\"uacrf.io/compensated\":\"true\"")
                )))
                .andRespond(withSuccess("{\"kind\":\"Deployment\"}", MediaType.APPLICATION_JSON));

        live.setRestClientForTesting(builder.build());

        var liveOutcome = live.execute(auth, "urn:uacrf:svc:checkout", "v42", true);
        assertTrue(liveOutcome.succeeded());
        assertTrue(liveOutcome.summary().contains("Patched live Kubernetes Deployment [prod-checkout/checkout]"));

        var compOutcome = live.compensate(auth, "urn:uacrf:svc:checkout", "v43", true);
        assertTrue(compOutcome.succeeded());
        assertTrue(compOutcome.summary().contains("Compensated Kubernetes Deployment [prod-checkout/checkout]"));

        mockServer.verify();
    }
}
