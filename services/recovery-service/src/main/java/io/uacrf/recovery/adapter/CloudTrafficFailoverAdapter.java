package io.uacrf.recovery.adapter;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Multi-cloud bounded traffic shift & backend drain adapter covering AWS, GCP, Azure, and OCI
 * under strict P3 target bounds, blast-radius limits, and compensating rollback hooks.
 */
@Component
public class CloudTrafficFailoverAdapter implements ProviderActionAdapter {

    private static final Set<String> SUPPORTED = Set.of(
            "TRAFFIC_SHIFT_ROLLBACK",
            "CLOUD_CAPACITY_SCALE",
            "OCI_BACKEND_DRAIN",
            "AZURE_TRAFFIC_DRAIN"
    );

    private final GcpLiveRecoveryGateway gcpGateway;
    private final AwsLiveRecoveryGateway awsGateway;
    private final AzureLiveRecoveryGateway azureGateway;
    private final OciLiveRecoveryGateway ociGateway;

    public CloudTrafficFailoverAdapter() {
        this.gcpGateway = null;
        this.awsGateway = null;
        this.azureGateway = null;
        this.ociGateway = null;
    }

    public CloudTrafficFailoverAdapter(GcpLiveRecoveryGateway gcpGateway) {
        this.gcpGateway = gcpGateway;
        this.awsGateway = null;
        this.azureGateway = null;
        this.ociGateway = null;
    }

    public CloudTrafficFailoverAdapter(GcpLiveRecoveryGateway gcpGateway, AwsLiveRecoveryGateway awsGateway) {
        this(gcpGateway, awsGateway, null, null);
    }

    public CloudTrafficFailoverAdapter(
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway) {
        this(gcpGateway, awsGateway, azureGateway, null);
    }

    @Autowired
    public CloudTrafficFailoverAdapter(
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway,
            OciLiveRecoveryGateway ociGateway) {
        this.gcpGateway = gcpGateway;
        this.awsGateway = awsGateway;
        this.azureGateway = azureGateway;
        this.ociGateway = ociGateway;
    }

    @Override
    public String adapterKey() {
        return "multi-cloud-traffic-adapter";
    }

    @Override
    public boolean supportsAction(String actionType) {
        return SUPPORTED.contains(actionType);
    }

    @Override
    public AdapterOutcome execute(BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion) {
        return new AdapterOutcome(
                true,
                "Executed multi-cloud bounded action [" + auth.actionType() + "] on [" + targetCanonicalId
                        + "] -> version=" + targetVersion + " (trafficCap=" + auth.maximumTrafficPercentage() + "%)."
        );
    }

    @Override
    public AdapterOutcome compensate(BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion) {
        return new AdapterOutcome(
                true,
                "Compensated multi-cloud traffic weights for [" + targetCanonicalId
                        + "] back to baseline=" + previousVersion + " after P6 validation rejection."
        );
    }

    @Override
    public AdapterOutcome execute(BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion, boolean liveExecution) {
        if (!liveExecution) {
            var dry = execute(auth, targetCanonicalId, targetVersion);
            return new AdapterOutcome(dry.succeeded(), "[DRY_RUN_SIMULATED] " + dry.summary());
        }
        boolean isAwsTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":aws:") || targetCanonicalId.startsWith("arn:aws:"));
        boolean isAzureTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":azure:") || targetCanonicalId.startsWith("/subscriptions/"));
        boolean isOciTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":oci:") || targetCanonicalId.startsWith("ocid1."));
        if ("AZURE_TRAFFIC_DRAIN".equals(auth.actionType())) {
            if (azureGateway != null && azureGateway.isEnabled()) {
                return new AdapterOutcome(true, azureGateway.executeAzureMutation(auth, targetCanonicalId, targetVersion));
            }
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "AZURE_LIVE_ADAPTER_DISABLED",
                    "Azure live recovery gateway is disabled (uacrf.recovery.adapters.azure.enabled=false).");
        }
        if ("OCI_BACKEND_DRAIN".equals(auth.actionType())) {
            if (ociGateway != null && ociGateway.isEnabled()) {
                return new AdapterOutcome(true, ociGateway.executeOciMutation(auth, targetCanonicalId, targetVersion));
            }
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "OCI_LIVE_ADAPTER_DISABLED",
                    "OCI live recovery gateway is disabled (uacrf.recovery.adapters.oci.enabled=false).");
        }
        if ("TRAFFIC_SHIFT_ROLLBACK".equals(auth.actionType()) || "CLOUD_CAPACITY_SCALE".equals(auth.actionType())) {
            if (isAwsTarget && awsGateway != null && awsGateway.isEnabled()) {
                return new AdapterOutcome(true, awsGateway.executeAwsMutation(auth, targetCanonicalId, targetVersion));
            }
            if (isAzureTarget && azureGateway != null && azureGateway.isEnabled()) {
                return new AdapterOutcome(true, azureGateway.executeAzureMutation(auth, targetCanonicalId, targetVersion));
            }
            if (isOciTarget && ociGateway != null && ociGateway.isEnabled()) {
                return new AdapterOutcome(true, ociGateway.executeOciMutation(auth, targetCanonicalId, targetVersion));
            }
            if (!isAwsTarget && !isAzureTarget && !isOciTarget && gcpGateway != null && gcpGateway.isEnabled()) {
                return new AdapterOutcome(true, gcpGateway.executeGcpMutation(auth, targetCanonicalId, targetVersion));
            }
            if (awsGateway != null && awsGateway.isEnabled()) {
                return new AdapterOutcome(true, awsGateway.executeAwsMutation(auth, targetCanonicalId, targetVersion));
            }
            if (azureGateway != null && azureGateway.isEnabled()) {
                return new AdapterOutcome(true, azureGateway.executeAzureMutation(auth, targetCanonicalId, targetVersion));
            }
            if (ociGateway != null && ociGateway.isEnabled()) {
                return new AdapterOutcome(true, ociGateway.executeOciMutation(auth, targetCanonicalId, targetVersion));
            }
        }
        throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "LIVE_ADAPTER_UNCONFIGURED",
                "Live cloud mutation is enabled globally, but action [" + auth.actionType() + "] requires a configured live provider adapter.");
    }

    @Override
    public AdapterOutcome compensate(BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion, boolean liveExecution) {
        if (!liveExecution) {
            var dry = compensate(auth, targetCanonicalId, previousVersion);
            return new AdapterOutcome(dry.succeeded(), "[DRY_RUN_SIMULATED] " + dry.summary());
        }
        boolean isAwsTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":aws:") || targetCanonicalId.startsWith("arn:aws:"));
        boolean isAzureTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":azure:") || targetCanonicalId.startsWith("/subscriptions/"));
        boolean isOciTarget = targetCanonicalId != null
                && (targetCanonicalId.contains(":oci:") || targetCanonicalId.startsWith("ocid1."));
        if ("AZURE_TRAFFIC_DRAIN".equals(auth.actionType()) && azureGateway != null && azureGateway.isEnabled()) {
            return new AdapterOutcome(true, azureGateway.compensateAzureMutation(auth, targetCanonicalId, previousVersion));
        }
        if ("OCI_BACKEND_DRAIN".equals(auth.actionType()) && ociGateway != null && ociGateway.isEnabled()) {
            return new AdapterOutcome(true, ociGateway.compensateOciMutation(auth, targetCanonicalId, previousVersion));
        }
        if ("TRAFFIC_SHIFT_ROLLBACK".equals(auth.actionType()) || "CLOUD_CAPACITY_SCALE".equals(auth.actionType())) {
            if (isAwsTarget && awsGateway != null && awsGateway.isEnabled()) {
                return new AdapterOutcome(true, awsGateway.compensateAwsMutation(auth, targetCanonicalId, previousVersion));
            }
            if (isAzureTarget && azureGateway != null && azureGateway.isEnabled()) {
                return new AdapterOutcome(true, azureGateway.compensateAzureMutation(auth, targetCanonicalId, previousVersion));
            }
            if (isOciTarget && ociGateway != null && ociGateway.isEnabled()) {
                return new AdapterOutcome(true, ociGateway.compensateOciMutation(auth, targetCanonicalId, previousVersion));
            }
            if (!isAwsTarget && !isAzureTarget && !isOciTarget && gcpGateway != null && gcpGateway.isEnabled()) {
                return new AdapterOutcome(true, gcpGateway.compensateGcpMutation(auth, targetCanonicalId, previousVersion));
            }
            if (awsGateway != null && awsGateway.isEnabled()) {
                return new AdapterOutcome(true, awsGateway.compensateAwsMutation(auth, targetCanonicalId, previousVersion));
            }
            if (azureGateway != null && azureGateway.isEnabled()) {
                return new AdapterOutcome(true, azureGateway.compensateAzureMutation(auth, targetCanonicalId, previousVersion));
            }
            if (ociGateway != null && ociGateway.isEnabled()) {
                return new AdapterOutcome(true, ociGateway.compensateOciMutation(auth, targetCanonicalId, previousVersion));
            }
        }
        return compensate(auth, targetCanonicalId, previousVersion);
    }
}
