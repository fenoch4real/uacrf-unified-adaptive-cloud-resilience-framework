import React, { useEffect, useRef, useState } from 'react';
import {
  Activity,
  BellRing,
  CheckCircle2,
  Cloud,
  Download,
  RefreshCw,
  ShieldAlert,
} from 'lucide-react';
import { edgeGet, edgePost, edgePut, formatEnumLabel, formatIso, formatUsd, riskTone, shortUrn } from '../lib/api';
import { PageProps } from './OverviewAndSetupPages';
import {
  BTN_EMERALD,
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  EmptyState,
  Field,
  INPUT_CLS,
  PageHeader,
  Pill,
  RawJsonToggle,
  SubNavTabs,
} from '../components/UiPrimitives';

export function ConnectionsPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const connections: any[] = data.connections || [];
  const adapters: any[] = data.adapters || [];
  const observations: any[] = data.observations || [];
  const streamPolicy = data.streamPolicy || {};
  const activeEnv = bootstrap.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || '').toUpperCase() === 'REGULATED',
  );

  const [packProvider, setPackProvider] = useState('AWS');
  const [packData, setPackData] = useState<Record<string, any> | null>(null);
  const [connName, setConnName] = useState('');
  const [connProvider, setConnProvider] = useState('AWS');
  const [connAccount, setConnAccount] = useState('');
  const [connRegions, setConnRegions] = useState('');
  const [connRole, setConnRole] = useState('');
  const [pollRegion, setPollRegion] = useState('');
  const [pollAccount, setPollAccount] = useState('');
  const [continuousStream, setContinuousStream] = useState(Boolean(streamPolicy.continuousEnabled));
  const [promService, setPromService] = useState('');
  const [promAvail, setPromAvail] = useState('');
  const [promErr, setPromErr] = useState('');
  const [promAge, setPromAge] = useState('');
  const [pdTitle, setPdTitle] = useState('');
  const [sectionTab, setSectionTab] = useState<'all' | 'cloud' | 'obs' | 'feeds'>('all');
  const [obsSourceFilter, setObsSourceFilter] = useState('ALL');
  const [verifyingConnId, setVerifyingConnId] = useState<string | null>(null);
  const [verifyResults, setVerifyResults] = useState<Record<string, any>>({});

  async function verifyConnectionBoundary(connectionId: string) {
    setVerifyingConnId(connectionId);
    try {
      const res = await edgePost(
        `/v1/connections/${connectionId}/verify?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
        {},
      );
      if (res.ok && res.data) {
        const verified = Boolean(res.data.verified ?? res.data.passed);
        setVerifyResults((prev) => ({ ...prev, [connectionId]: res.data }));
        onNotify(
          verified ? 'success' : 'info',
          `${String(res.data.provider || 'Cloud')} IAM check: ${String(res.data.status || (verified ? 'VERIFIED_READ_ONLY' : 'NEEDS_CONFIG'))}`,
        );
        onRefresh();
      } else {
        onNotify('error', res.error || 'Connection verification failed');
      }
    } finally {
      setVerifyingConnId(null);
    }
  }

  async function saveStreamPolicy(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/telemetry/stream-policy', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      continuousEnabled: !continuousStream,
      updatedBy: bootstrap.actorName,
    });
    if (res.ok) {
      setContinuousStream(!continuousStream);
      onNotify('info', `Telemetry stream mode set to ${!continuousStream ? 'CONTINUOUS_STREAM' : 'ON_DEMAND_ONLY'}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to update stream policy');
    }
  }

  async function createMultiRegionConn(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/connections', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      connectionName: connName,
      provider: connProvider,
      accessLevel: 'READ_ONLY',
      externalAccountId: connAccount,
      roleArnOrProfile: connRole,
      regions: connRegions,
    });
    if (res.ok) {
      onNotify('success', `Connected ${connProvider} (${connRegions}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Connection creation failed');
    }
  }

  async function runInventoryPoll(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/inventory/poll', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      provider: connProvider,
      externalAccountId: pollAccount,
      region: pollRegion,
    });
    if (res.ok) {
      onNotify('success', `Polled ${connProvider} inventory in ${pollRegion}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Inventory poll failed');
    }
  }

  useEffect(() => {
    let active = true;
    edgeGet(`/v1/connections/onboarding-pack?provider=${packProvider}&tenantId=${bootstrap.tenantId}`).then((res) => {
      if (active && res.ok) setPackData(res.data);
    });
    return () => {
      active = false;
    };
  }, [packProvider, bootstrap.tenantId]);

  async function runPrometheusImport(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/telemetry/import/prometheus', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: promService,
      availabilityPct: Number(promAvail),
      errorRatePct: Number(promErr),
      p99LatencyMs: 145,
      freshnessAgeSeconds: Number(promAge || 0),
      maxFreshnessSeconds: 300,
    });
    if (res.ok) {
      onNotify(
        'success',
        `Prometheus SLI imported (${res.data?.observationsIngested ?? 0} metrics · outcome: ${res.data?.evaluationOutcome}).`,
      );
      onRefresh();
    } else {
      onNotify('error', res.error || 'Prometheus SLI import failed');
    }
  }

  async function sendIncidentWebhook(kind: 'pagerduty' | 'traversal') {
    if (!promService.trim() && kind === 'pagerduty' && !pdTitle.trim()) {
      onNotify('error', 'Enter a Target Service Canonical ID and Incident Title first.');
      return;
    }
    const targetCid = promService.trim() || 'urn:uacrf:svc:checkout';
    const res =
      kind === 'pagerduty'
        ? await edgePost('/v1/telemetry/webhooks/pagerduty', {
            tenantId: bootstrap.tenantId,
            environmentId: bootstrap.environmentId,
            eventType: 'incident.triggered',
            incidentId: 'PD-LIVE-101',
            serviceCanonicalId: targetCid,
            urgency: 'HIGH',
            status: 'triggered',
            title: pdTitle.trim() || 'Elevated 502s incident webhook test',
          })
        : await edgePost('/v1/telemetry/webhooks/traversal', {
            tenantId: bootstrap.tenantId,
            environmentId: bootstrap.environmentId,
            incidentId: 'TRV-AI-209',
            serviceCanonicalId: targetCid,
            suspectedDependencyCanonicalId: 'urn:uacrf:cloud:aws:kms:shared-cmk',
            rootCauseHypothesis: 'Traversal AI-SRE flagged cross-region KMS throttle during traffic spike',
            confidence: 0.89,
            severity: 'HIGH',
            recommendedAction: 'SHIFT_TRAFFIC_EU_WEST_1',
          });
    if (res.ok) {
      onNotify('info', `${kind.toUpperCase()} signal normalized (${res.data?.evaluationOutcome}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Webhook simulation failed');
    }
  }

  const sandboxUrl = bootstrap.chaosSandboxUrl || 'http://localhost:8490';

  return (
    <div>
      <PageHeader
        eyebrow="S03 Read-Only Discovery · Zero-Assumption Feeds"
        title="Cloud Connections & Telemetry"
        subtitle="Attach read-only cloud connectors, Day-1 Prometheus/Datadog SLI importers, and PagerDuty/Traversal webhooks without exposing write credentials."
        actions={
          !isProd ? (
            <a href={sandboxUrl} target="_blank" rel="noopener noreferrer" className={BTN_SECONDARY}>
              Open Chaos Sandbox (:8490) →
            </a>
          ) : undefined
        }
      />

      <div className="mb-5 flex flex-wrap gap-2">
        {[
          { key: 'all', label: 'All Sections' },
          { key: 'cloud', label: 'Cloud Connectors & IaC' },
          { key: 'obs', label: 'Prometheus & Incident Webhooks' },
          { key: 'feeds', label: `Registered Feeds (${connections.length}) & Adapters (${adapters.length})` },
        ].map((tab) => (
          <button
            key={tab.key}
            type="button"
            onClick={() => setSectionTab(tab.key as any)}
            className={`rounded-full border px-3 py-1 text-xs font-semibold transition ${
              sectionTab === tab.key
                ? 'border-slate-950 bg-slate-950 text-white'
                : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Active Connections & Adapters shown first so connected feeds are immediately visible */}
      {(sectionTab === 'all' || sectionTab === 'feeds') && (
        <div className="mb-6 grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-6">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Registered Connections ({connections.length})
          </h2>
          {connections.length === 0 ? (
            <EmptyState title="No Cloud Connections Yet" description="Add your first read-only cloud connector in Setup Wizard or attach one below." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {connections.map((c) => {
                const cid = String(c.connectionId);
                const vr = verifyResults[cid];
                return (
                  <div key={cid} className="rounded-xl border border-slate-200 p-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="flex items-center gap-2 font-bold text-slate-950">
                          <Cloud className="h-3.5 w-3.5 text-emerald-700" />
                          {String(c.connectionName)}
                        </div>
                        <div className="mt-0.5 text-slate-500">
                          {String(c.provider)} · {String(c.accessLevel)} · {formatIso(c.lastCollectedAt)}
                        </div>
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <Pill tone={riskTone(c.status)}>{String(c.status)}</Pill>
                        <button
                          type="button"
                          disabled={verifyingConnId === cid}
                          onClick={() => verifyConnectionBoundary(cid)}
                          className={BTN_SECONDARY}
                        >
                          {verifyingConnId === cid ? 'Verifying...' : 'Verify IAM Boundary'}
                        </button>
                      </div>
                    </div>
                    {vr && Array.isArray(vr.checks) && (
                      <div className="mt-2.5 grid gap-1.5 border-t border-slate-100 pt-2 sm:grid-cols-2">
                        {vr.checks.map((chk: any, idx: number) => (
                          <div
                            key={`${cid}-chk-${idx}`}
                            title={String(chk.detail || '')}
                            className={`rounded-md border px-2 py-1.5 text-[10.5px] ${
                              chk.passed
                                ? 'border-emerald-200 bg-emerald-50/70 text-emerald-900'
                                : 'border-amber-200 bg-amber-50 text-amber-900'
                            }`}
                          >
                            <div className="font-bold">
                              {chk.passed ? 'PASS' : 'NEEDS ACTION'} · {String(chk.checkName || chk.name || '')}
                            </div>
                            {chk.detail && (
                              <div className="mt-0.5 text-[10px] leading-snug opacity-80">{String(chk.detail)}</div>
                            )}
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </Card>

        <Card className="min-w-0 p-5 lg:col-span-6">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Registered Telemetry Adapters ({adapters.length}) · Observations ({observations.length})
          </h2>
          <div className="flex flex-wrap gap-2">
            {adapters.map((a) => (
              <Pill key={String(a.providerKey)} tone="slate">
                {String(a.providerKey)} · {String(a.telemetrySource)}
              </Pill>
            ))}
          </div>
          {observations.length > 0 && (() => {
            const obsCategories = ['ALL', ...Array.from(new Set(observations.map((o) => String(o.provider || o.telemetrySource || 'OTHER').toUpperCase())))];
            const filteredObs = obsSourceFilter === 'ALL'
              ? observations
              : observations.filter((o) => String(o.provider || o.telemetrySource || 'OTHER').toUpperCase() === obsSourceFilter);
            return (
              <div className="mt-4 border-t border-slate-200 pt-3">
                <div className="mb-2 flex flex-wrap items-center gap-1.5">
                  {obsCategories.map((cat) => (
                    <button
                      key={cat}
                      type="button"
                      onClick={() => setObsSourceFilter(cat)}
                      className={`rounded-full border px-2 py-0.5 text-[10px] font-semibold transition ${
                        obsSourceFilter === cat
                          ? 'border-slate-900 bg-slate-900 text-white'
                          : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100'
                      }`}
                    >
                      {cat}
                    </button>
                  ))}
                </div>
                <div
                  tabIndex={0}
                  role="region"
                  aria-label="Recent live telemetry observations"
                  className="max-h-64 overflow-y-auto rounded-lg border border-slate-100 bg-slate-50/50 px-2.5 text-xs focus:outline-2 focus:outline-emerald-600"
                >
                  {filteredObs.slice(0, 25).map((o) => (
                    <div key={String(o.observationId)} className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 py-1.5 last:border-b-0">
                      <div className="min-w-0 flex-1">
                        <div className="font-mono-code truncate font-semibold text-slate-800">
                          {String(o.metricName)} <span className="font-normal text-slate-500">({String(o.telemetrySource)})</span>
                        </div>
                        <div className="truncate text-[10px] text-slate-500">
                          {shortUrn(o.subjectCanonicalId)} · {String(o.provider || 'OBS')} · {formatIso(o.occurredAt || o.ingestedAt)}
                        </div>
                      </div>
                      <Pill tone={riskTone(o.severity === 'INFO' ? 'NORMAL' : o.severity)}>
                        {String(o.metricValue ?? '--')} {String(o.unit || '')}
                      </Pill>
                    </div>
                  ))}
                </div>
              </div>
            );
          })()}
        </Card>
        </div>
      )}

      {/* Stream Policy & Multi-Account/Region Cloud Connector */}
      {(sectionTab === 'all' || sectionTab === 'cloud') && (
        <>
          <div className="mb-6 grid gap-6 lg:grid-cols-2">
            <Card className="p-5">
              <h2 className="font-display mb-3 text-base font-bold text-slate-950">Multi-Account Cloud Connector</h2>
              <form id="createConnectionForm" onSubmit={createMultiRegionConn} className="space-y-3 text-xs">
                <div className="grid grid-cols-2 gap-2.5">
                  <Field label="Connection Name" htmlFor="connNameInput">
                    <input id="connNameInput" aria-label="connName" value={connName} onChange={(e) => setConnName(e.target.value)} className={INPUT_CLS} placeholder="e.g. AWS Multi-Account Connector" required />
                  </Field>
                  <Field label="Cloud Provider" htmlFor="connProviderSelect">
                    <select id="connProviderSelect" aria-label="connProvider" value={connProvider} onChange={(e) => setConnProvider(e.target.value)} className={INPUT_CLS}>
                      <option value="AWS">AWS</option>
                      <option value="GCP">GCP</option>
                      <option value="AZURE">Azure</option>
                      <option value="OCI">OCI</option>
                    </select>
                  </Field>
                </div>
                <div className="grid grid-cols-2 gap-2.5">
                  <Field label="Account / Project ID" htmlFor="connAccount">
                    <input aria-label="connAccount" id="connAccount" value={connAccount} onChange={(e) => setConnAccount(e.target.value)} className={INPUT_CLS} placeholder="e.g. 123456789012" />
                  </Field>
                  <Field label="Target Regions" htmlFor="connRegions">
                    <input aria-label="connRegions" id="connRegions" value={connRegions} onChange={(e) => setConnRegions(e.target.value)} className={INPUT_CLS} placeholder="e.g. us-east-1,us-west-2" />
                  </Field>
                </div>
                <Field label="Read-Only Role ARN / Service Account" htmlFor="connRole">
                  <input aria-label="connRole" id="connRole" value={connRole} onChange={(e) => setConnRole(e.target.value)} className={INPUT_CLS} placeholder="e.g. arn:aws:iam::123456789012:role/UacrfReadOnlyAudit" />
                </Field>
                <button type="submit" className={`${BTN_PRIMARY} w-full`}>Attach Read-Only Cloud Account</button>
              </form>
            </Card>

            <Card className="p-5">
              <h2 className="font-display mb-3 text-base font-bold text-slate-950">Stream Mode &amp; Targeted Inventory Poll</h2>
              <form id="streamPolicyForm" onSubmit={saveStreamPolicy} className="mb-4 flex items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-xs">
                <span>Telemetry Mode: <strong>{streamPolicy.streamMode || (continuousStream ? 'CONTINUOUS_STREAM' : 'ON_DEMAND_ONLY')}</strong></span>
                <button type="submit" className={BTN_SECONDARY}>
                  {continuousStream ? 'Switch to ON_DEMAND' : 'Enable Continuous Stream'}
                </button>
              </form>
              <form onSubmit={runInventoryPoll} className="space-y-3 text-xs">
                <p className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-[11px] text-slate-600">
                  Live polls invoke real cloud discovery APIs and fail closed (<code className="font-mono-code">412</code>) unless provider credentials/adapters are enabled; use Chaos Sandbox (<code className="font-mono-code">:8490</code>) for synthetic multi-cloud simulation.
                </p>
                <div className="grid grid-cols-2 gap-2.5">
                  <Field label="Poll Account / Subscription" htmlFor="pollAccount">
                    <input aria-label="pollAccount" id="pollAccount" value={pollAccount} onChange={(e) => setPollAccount(e.target.value)} className={INPUT_CLS} placeholder="e.g. 123456789012" required />
                  </Field>
                  <Field label="Target Region" htmlFor="pollRegion">
                    <input aria-label="pollRegion" id="pollRegion" value={pollRegion} onChange={(e) => setPollRegion(e.target.value)} className={INPUT_CLS} placeholder="e.g. us-east-1" required />
                  </Field>
                </div>
                <button type="submit" className={`${BTN_EMERALD} w-full`}>Run Live Read-Only Inventory Poll</button>
              </form>
            </Card>
          </div>

          {/* 1-Click Read-Only Cloud Onboarding IaC Pack */}
          <Card className="mb-6 p-5">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-display text-base font-bold text-slate-950">
                  1-Click Read-Only Cloud Onboarding IaC Pack
                </h2>
                <p className="text-xs text-slate-600">
                  Copy minimal least-privilege Terraform / IAM trust policy scoped cleanly with tenant ExternalId.
                </p>
              </div>
              <select
                id="packProviderSelect"
                aria-label="Onboarding Pack Cloud Provider"
                value={packProvider}
                onChange={(e) => setPackProvider(e.target.value)}
                className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-900"
              >
                <option value="AWS">AWS (IAM AssumeRole)</option>
                <option value="GCP">GCP (Workload Identity)</option>
                <option value="AZURE">Azure (Reader RBAC)</option>
                <option value="OCI">OCI (Compartment Policy)</option>
              </select>
            </div>
            <pre tabIndex={0}
              id="iacSnippetBox"
              className="font-mono-code max-h-56 overflow-auto rounded-xl bg-slate-950 p-4 text-[11px] text-emerald-300"
            >
              {packData?.snippet || `# Generating ${packProvider} read-only Terraform onboarding snippet for ${bootstrap.tenantId}...`}
            </pre>
          </Card>
        </>
      )}

      {/* Day-1 Observability & AI-SRE Bridge */}
      {(sectionTab === 'all' || sectionTab === 'obs') && (
        <div className="mb-6 grid gap-6 lg:grid-cols-2">
          <Card className="p-5">
            <h2 className="font-display mb-2 text-base font-bold text-slate-950">
              Prometheus / Datadog SLI Importer
            </h2>
            <p className="mb-3 text-xs text-slate-600">
              Push live Prometheus SLI samples into S03; samples older than 300s automatically hold as UNKNOWN.
            </p>
            <form onSubmit={runPrometheusImport} className="space-y-3">
              <Field label="Target Service Canonical ID" htmlFor="promServiceInput">
                <input id="promServiceInput" aria-label="promService" value={promService} onChange={(e) => setPromService(e.target.value)} placeholder="e.g. urn:uacrf:service:checkout-api" className={INPUT_CLS} required />
              </Field>
              <div className="grid grid-cols-3 gap-2">
                <Field label="Avail %" htmlFor="promAvailInput">
                  <input id="promAvailInput" aria-label="promAvail" value={promAvail} onChange={(e) => setPromAvail(e.target.value)} placeholder="e.g. 99.2" className={INPUT_CLS} required />
                </Field>
                <Field label="5xx %" htmlFor="promErrInput">
                  <input id="promErrInput" aria-label="promErr" value={promErr} onChange={(e) => setPromErr(e.target.value)} placeholder="e.g. 2.1" className={INPUT_CLS} required />
                </Field>
                <Field label="Age (s)" htmlFor="promAgeInput">
                  <input id="promAgeInput" aria-label="promAge" value={promAge} onChange={(e) => setPromAge(e.target.value)} placeholder="e.g. 25" className={INPUT_CLS} />
                </Field>
              </div>
              <button type="submit" className={`${BTN_EMERALD} w-full`}>
                <Activity className="h-3.5 w-3.5" /> Ingest Prometheus SLI Batch
              </button>
            </form>
          </Card>

          <Card className="p-5">
            <h2 className="font-display mb-2 text-base font-bold text-slate-950">
              PagerDuty &amp; Traversal AI-SRE Webhook Bridge
            </h2>
            <p className="mb-3 text-xs text-slate-600">
              External alerts &amp; AI hypotheses are normalized into advisory evidence only — execution stays gated on P1–P7.
            </p>
            <div className="space-y-3">
              <Field label="Incident Title / Hypothesis Summary" htmlFor="pdTitleInput">
                <input id="pdTitleInput" aria-label="pdTitle" value={pdTitle} onChange={(e) => setPdTitle(e.target.value)} placeholder="e.g. Elevated 502s across us-east-1 payment gateway" className={INPUT_CLS} />
              </Field>
              <div className="flex flex-wrap gap-2">
                <button type="button" onClick={() => sendIncidentWebhook('pagerduty')} className={`${BTN_PRIMARY} flex-1`}>
                  <BellRing className="h-3.5 w-3.5" /> Test PagerDuty Webhook
                </button>
                <button type="button" onClick={() => sendIncidentWebhook('traversal')} className={`${BTN_SECONDARY} flex-1`}>
                  Test Traversal AI-SRE Triage
                </button>
              </div>
            </div>
          </Card>
        </div>
      )}

    </div>
  );
}

export function AccessRolesAuditPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const memberships: any[] = data.memberships || [];
  const invites: any[] = data.invites || [];
  const grants: any[] = data.grants || [];
  const [email, setEmail] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [role, setRole] = useState('AUDITOR');
  const activePath = typeof window !== 'undefined' ? window.location.pathname : '/settings/access';

  async function sendInvite(e: React.FormEvent) {
    e.preventDefault();
    const resolvedName =
      displayName.trim() ||
      email.split('@')[0].replace(/[._-]+/g, ' ').trim() ||
      'Invited Member';
    const inviteKind = role === 'AUDITOR' ? 'EXTERNAL_AUDITOR' : 'INTERNAL_USER';
    const res = await edgePost('/v1/invites', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      inviteKind,
      email,
      displayName: resolvedName,
      suggestedRole: role,
    });
    if (res.ok) {
      onNotify('success', `Invitation issued for ${resolvedName} (${role}).`);
      setEmail('');
      setDisplayName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Invite creation failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S01 Identity & Separation of Duties"
        title="Team Access, Invites & Audit Trail"
        subtitle="Enforce independent reviewer and approver boundaries across sandboxes and production boundaries."
      />
      <SubNavTabs
        activeTo={activePath}
        tabs={[
          { to: '/settings/access', label: 'Team & Invites' },
          { to: '/settings/roles', label: 'Role Matrix' },
          { to: '/settings/audit', label: 'Authorization Audit' },
        ]}
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-2 text-base font-bold text-slate-950">Invite teammate or external auditor</h2>
          <form onSubmit={sendInvite} className="space-y-3">
            <Field label="Recipient Name" htmlFor="inviteNameInput">
              <input
                id="inviteNameInput"
                aria-label="Invite Display Name"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder="External Auditor Name"
                className={INPUT_CLS}
              />
            </Field>
            <Field label="Recipient Email" htmlFor="inviteEmailInput">
              <input id="inviteEmailInput" aria-label="email"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="auditor@partner-firm.com"
                className={INPUT_CLS}
                required
              />
            </Field>
            <Field label="Scoped Role" htmlFor="inviteRoleSelect">
              <select id="inviteRoleSelect" aria-label="role" value={role} onChange={(e) => setRole(e.target.value)} className={INPUT_CLS}>
                <option value="AUDITOR">External Auditor (Read-Only)</option>
                <option value="APPROVER">Independent Security Approver</option>
                <option value="OPERATOR">SRE Operator</option>
                <option value="TENANT_ADMIN">Tenant Admin</option>
              </select>
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Send Scoped Invitation</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Active Memberships ({memberships.length}) · Pending Invites ({invites.length}) · Grants ({grants.length})
          </h2>
          <div className="space-y-2 text-xs">
            {memberships.map((m, i) => (
              <div key={String(m.membershipId || i)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                <span className="font-semibold text-slate-950">{String(m.displayName || m.email || m.principalId)}</span>
                <Pill tone="slate">{String(m.capability || m.role || 'OPERATOR')}</Pill>
              </div>
            ))}
            {invites.map((inv) => {
              const invStatus = String(inv.inviteStatus || inv.status || 'PENDING');
              return (
                <div key={String(inv.inviteId)} className="flex items-center justify-between rounded-xl border border-amber-200 bg-amber-50/40 p-3">
                  <span>{String(inv.displayName || inv.email)} · {String(inv.email)} ({String(inv.suggestedRole || inv.role || 'Member')})</span>
                  <Pill tone={riskTone(invStatus)}>{invStatus}</Pill>
                </div>
              );
            })}
          </div>
        </Card>
      </div>
    </div>
  );
}

export function WebhooksAndGatePage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const webhooks: any[] = data.webhooks || [];
  const deliveries: any[] = data.deliveries || [];
  const freezeState = data.freezeState || {};
  const freezeActive = Boolean(freezeState.freezeActive ?? freezeState.frozen);
  const [whName, setWhName] = useState('');
  const [whChannel, setWhChannel] = useState('SLACK_BLOCKS');
  const [whUrl, setWhUrl] = useState('');
  const [freezeProvider, setFreezeProvider] = useState(String(freezeState.provider || 'PAGERDUTY'));
  const [ciService, setCiService] = useState('');
  const [ciSharedKms, setCiSharedKms] = useState(true);
  const [ciResult, setCiResult] = useState<any | null>(null);

  async function toggleOncallFreeze() {
    const next = !freezeActive;
    const res = await edgePost('/v1/reporting/integrations/oncall-freeze', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      provider: freezeProvider,
      freezeActive: next,
      activeIncidentRef: next ? `INC-${Date.now().toString().slice(-4)}` : null,
      oncallPrimaryEmail: 'sre-primary@customer.example',
      reason: next ? `Activated ${freezeProvider} incident freeze via UX01` : `Cleared ${freezeProvider} change freeze via UX01`,
    });
    if (res.ok) {
      onNotify('info', next ? `Activated ${freezeProvider} change freeze.` : 'Cleared on-call change freeze.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to update on-call freeze');
    }
  }

  async function addWebhook(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/reporting/webhooks', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      subscriptionName: whName.trim(),
      channelType: whChannel,
      targetUrl: whUrl.trim(),
      eventTypes: 'proposal.created,recovery.completed',
    });
    if (res.ok) {
      setWhName('');
      setWhUrl('');
      onNotify('success', `Subscribed ${whChannel} webhook.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Webhook registration failed');
    }
  }

  async function toggleWebhook(webhookId: string, nextEnabled: boolean) {
    const res = await edgePost(
      `/v1/reporting/webhooks/${webhookId}/toggle?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}&enabled=${nextEnabled}`,
      {},
    );
    if (res.ok) {
      onNotify('info', nextEnabled ? 'Webhook enabled.' : 'Webhook paused.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to update webhook state');
    }
  }

  async function testWebhook(webhookId: string) {
    const res = await edgePost(
      `/v1/reporting/webhooks/${webhookId}/test?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
      {},
    );
    if (res.ok) {
      onNotify('success', `Webhook delivery verified (${res.data?.lastDeliveryStatus || 'TEST_EVENT_SIGNED_OK'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Webhook test failed');
    }
  }

  async function testCiGate() {
    if (!ciService.trim()) {
      onNotify('error', 'Enter a Target Service Canonical ID to evaluate.');
      return;
    }
    const res = await edgePost('/v1/policy/ci-gate', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: ciService.trim(),
      environmentKind: 'PRODUCTION',
      declaredDependencies: ['urn:uacrf:tf:aws_kms_key.shared'],
      sharedResources: ciSharedKms ? ['KMS_KEY:urn:uacrf:tf:aws_kms_key.shared'] : [],
      multiRegionRequired: true,
      reversible: true,
      blastRadiusCount: 1,
      runbookCertified: !ciSharedKms,
      proposedSloTargetPct: 99.95,
    });
    setCiResult(res.data || { decision: 'BLOCK', status: res.status });
    if (res.ok && res.data?.decision === 'ALLOW') {
      onNotify('success', 'Shift-Left CI Gate: ALLOW (zero shared-fate SPOFs detected).');
    } else {
      onNotify('info', `Shift-Left CI Gate decision: ${res.data?.decision || 'BLOCK'}`);
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="GitOps & On-Call Guardrails"
        title="Webhooks, Change Freeze & Shift-Left CI Gate"
        subtitle="Block pull requests introducing shared-fate IdP/KMS/DNS traps before production deploy using Terraform tfplan.json analysis."
      />
      <div className="mb-6 grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Shift-Left CI/CD & GitOps SPOF Gate</h2>
          <p className="mb-3 text-xs text-slate-600">
            Mirrors <code className="font-mono-code">infra/scripts/uacrf-ci-gate.sh --tfplan tfplan.json</code> against live OPA policy.
          </p>
          <div className="space-y-3 text-xs">
            <Field label="Target Service Canonical ID" htmlFor="ciServiceInput">
              <input id="ciServiceInput" aria-label="ciService" value={ciService} onChange={(e) => setCiService(e.target.value)} placeholder="e.g. urn:uacrf:service:checkout-api" className={INPUT_CLS} />
            </Field>
            <label className="flex items-center gap-2 font-medium text-slate-800">
              <input
                type="checkbox"
                checked={ciSharedKms}
                onChange={(e) => setCiSharedKms(e.target.checked)}
                className="h-4 w-4 rounded border-slate-300"
              />
              Simulate Single-Region Shared <code className="font-mono-code">aws_kms_key</code> Trap in Terraform Plan
            </label>
            <button type="button" onClick={testCiGate} className={`${BTN_PRIMARY} w-full`}>
              <ShieldAlert className="h-3.5 w-3.5" /> Evaluate PR / Terraform Release Gate
            </button>
            {ciResult && (
              <pre tabIndex={0} className="font-mono-code overflow-x-auto rounded-xl bg-slate-950 p-3 text-[11px] text-emerald-300">
                {JSON.stringify(ciResult, null, 2)}
              </pre>
            )}
          </div>
        </Card>

        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Outbound Webhooks & On-Call Freeze</h2>
          <form id="webhookSubscribeForm" onSubmit={addWebhook} className="space-y-3">
            <Field label="Subscription Name" htmlFor="whName">
              <input id="whName" aria-label="Webhook Subscription Name" value={whName} onChange={(e) => setWhName(e.target.value)} placeholder="e.g. SRE On-Call Incident Feed" className={INPUT_CLS} required />
            </Field>
            <Field label="Delivery Channel" htmlFor="whChannel">
              <select id="whChannel" aria-label="Webhook Channel" value={whChannel} onChange={(e) => setWhChannel(e.target.value)} className={INPUT_CLS}>
                <option value="SLACK_BLOCKS">Slack (Block Kit)</option>
                <option value="TEAMS_CARD">Microsoft Teams Card</option>
                <option value="PAGERDUTY_V2">PagerDuty v2</option>
                <option value="CLOUDEVENTS">CloudEvents / ERP FinOps</option>
                <option value="JIRA_ISSUE">Jira Issue</option>
                <option value="SERVICENOW_INCIDENT">ServiceNow Incident</option>
              </select>
            </Field>
            <Field label="HTTPS Endpoint URL" htmlFor="whUrl">
              <input id="whUrl" aria-label="Webhook Target URL" value={whUrl} onChange={(e) => setWhUrl(e.target.value)} placeholder="e.g. https://hooks.slack.com/services/T000/B000/XXXX" className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_EMERALD} w-full`}>Subscribe Webhook</button>
          </form>

          <div className="mt-4 border-t border-slate-200 pt-4 text-xs">
            <label htmlFor="freezeProvider" className="mb-1 block font-semibold text-slate-700">
              On-Call Freeze Integration
            </label>
            <div className="flex flex-wrap items-center gap-2">
              <select aria-label="freezeProvider" id="freezeProvider" value={freezeProvider} onChange={(e) => setFreezeProvider(e.target.value)} className={`${INPUT_CLS} flex-1 min-w-[160px]`}>
                <option value="PAGERDUTY">PagerDuty High-Urgency Lock</option>
                <option value="OPSGENIE">Opsgenie Incident Lock</option>
              </select>
              <Pill tone={freezeActive ? 'rose' : 'emerald'}>
                {freezeActive ? 'FROZEN' : 'CLEAR'}
              </Pill>
              <button type="button" onClick={toggleOncallFreeze} className={BTN_SECONDARY}>
                {freezeActive ? 'Clear Freeze' : 'Engage Freeze'}
              </button>
            </div>
          </div>
          {webhooks.length > 0 && (
            <div className="mt-4 space-y-2 border-t border-slate-200 pt-3 text-xs">
              <div className="font-semibold text-slate-700">
                Subscribed Endpoints ({webhooks.length}) · Delivery Log ({deliveries.length})
              </div>
              {webhooks.map((w) => {
                const wid = String(w.webhookId);
                const enabled = Boolean(w.enabled);
                return (
                  <div key={wid} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50/70 p-2.5">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-1.5 font-bold text-slate-950">
                        <span>{String(w.subscriptionName || 'Webhook')}</span>
                        <Pill tone="cobalt">{String(w.channelType || 'CLOUDEVENTS')}</Pill>
                        <Pill tone={enabled ? 'emerald' : 'slate'}>{enabled ? 'ACTIVE' : 'PAUSED'}</Pill>
                      </div>
                      <div className="font-mono-code mt-0.5 truncate text-[10.5px] text-slate-500">
                        {String(w.targetUrl)} · {String(w.lastDeliveryStatus || 'PENDING_TEST')}
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <button type="button" onClick={() => testWebhook(wid)} className={BTN_SECONDARY}>
                        Test
                      </button>
                      <button type="button" onClick={() => toggleWebhook(wid, !enabled)} className={BTN_SECONDARY}>
                        {enabled ? 'Pause' : 'Enable'}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function BillingPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const gateway = data.gatewayConfig || {};
  const sub = data.subscription || {};
  const invoices: any[] = data.invoices || [];

  const [stripeMode, setStripeMode] = useState(String(gateway.stripeMode || 'SANDBOX_SIMULATION'));
  const [publicBaseUrl, setPublicBaseUrl] = useState(String(gateway.publicBaseUrl || 'http://localhost:8080'));
  const [testApiKey, setTestApiKey] = useState('');
  const [testWebhookSecret, setTestWebhookSecret] = useState('');
  const [liveApiKey, setLiveApiKey] = useState('');
  const [liveWebhookSecret, setLiveWebhookSecret] = useState('');
  const [clearTestSecrets, setClearTestSecrets] = useState(false);
  const [clearLiveSecrets, setClearLiveSecrets] = useState(false);

  const plans: any[] = Array.isArray(data.billingPlans) && data.billingPlans.length > 0
    ? data.billingPlans
    : [
        { skuCode: 'SKU-ASSESS', name: '2-Week Diagnostic & P5 SPOF Audit', monthlyOrBaseUsd: 7500 },
        { skuCode: 'SKU-CONTROL', name: 'Continuous Resilience & Zero-Assumption OPA Control', monthlyOrBaseUsd: 4000 },
        { skuCode: 'SKU-EVIDENCE', name: 'Sovereign WORM Evidence & OSCAL Assurance Rooms', monthlyOrBaseUsd: 2500 },
        { skuCode: 'SKU-RECOVER', name: 'Bounded Two-Person Custody & 8-Layer Auto-Rollback', monthlyOrBaseUsd: 3500 },
        { skuCode: 'SKU-ADAPTIVE', name: 'Sector Governance, Safe AI Critics & Shadow ML Drift', monthlyOrBaseUsd: 3000 },
      ];
  const validEditions = ['ED-SAAS-MT', 'ED-SAAS-DED', 'ED-CUST-CLOUD', 'ED-REG-BOUNDARY'];

  const [skuCode, setSkuCode] = useState(String(sub.skuCode || 'SKU-CONTROL'));
  const [editionCode, setEditionCode] = useState(
    validEditions.includes(String(sub.editionCode || '')) ? String(sub.editionCode) : 'ED-CUST-CLOUD',
  );
  const [billEmail, setBillEmail] = useState(String(sub.billingEmail || ''));
  const dirtyRef = useRef(false);
  const envRef = useRef(bootstrap.environmentId);

  useEffect(() => {
    if (envRef.current !== bootstrap.environmentId) {
      envRef.current = bootstrap.environmentId;
      dirtyRef.current = false;
    }
    if (dirtyRef.current) return;
    if (gateway.stripeMode) setStripeMode(String(gateway.stripeMode));
    if (gateway.publicBaseUrl) setPublicBaseUrl(String(gateway.publicBaseUrl));
    if (sub.skuCode) setSkuCode(String(sub.skuCode));
    if (sub.editionCode) setEditionCode(String(sub.editionCode));
    if (sub.billingEmail) setBillEmail(String(sub.billingEmail));
  }, [bootstrap.environmentId, gateway.stripeMode, sub.skuCode, sub.editionCode, sub.billingEmail]);

  async function saveStripeKeys(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/reporting/billing/gateway-config', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      stripeMode,
      publicBaseUrl: publicBaseUrl.trim() || window.location.origin,
      testApiKey,
      testWebhookSecret,
      liveApiKey,
      liveWebhookSecret,
      clearTestSecrets,
      clearLiveSecrets,
    });
    if (res.ok) {
      onNotify('success', `Stripe gateway configuration saved (active mode: ${res.data?.stripeMode || stripeMode}).`);
      setTestApiKey('');
      setTestWebhookSecret('');
      setLiveApiKey('');
      setLiveWebhookSecret('');
      setClearTestSecrets(false);
      setClearLiveSecrets(false);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to save Stripe keys');
    }
  }

  async function saveSubscription(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/reporting/billing/subscription', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      skuCode,
      editionCode,
      billingCycle: 'ANNUAL',
      billingEmail: billEmail,
      autoErpSync: true,
    });
    if (res.ok) {
      onNotify('success', `Subscription plan saved (${skuCode} · ${editionCode}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to save subscription');
    }
  }

  async function generateInvoice() {
    const res = await edgePost(
      `/v1/reporting/billing/invoices/generate?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
      {},
    );
    if (res.ok) {
      onNotify('success', `Generated invoice ${res.data?.invoiceNumber || ''} ($${res.data?.totalUsd || '0.00'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Invoice generation failed');
    }
  }

  async function createStripeCheckout(invoiceId: string) {
    const res = await edgePost(
      `/v1/reporting/billing/invoices/${invoiceId}/checkout?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
      {},
    );
    if (res.ok) {
      onNotify(
        'success',
        `Checkout session created (${String(res.data?.stripeSessionId || 'ready')}).`,
      );
      onRefresh();
    } else {
      onNotify('error', res.error || 'Checkout creation failed');
    }
  }

  async function markPaid(invoiceId: string) {
    const res = await edgePost(
      `/v1/reporting/billing/invoices/${invoiceId}/mark-paid?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
      {},
    );
    if (res.ok) {
      onNotify('success', `Invoice marked PAID.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Mark paid failed');
    }
  }

  async function pushErp() {
    const res = await edgePost(
      `/v1/reporting/billing/erp-push?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`,
      {},
    );
    if (res.ok) {
      onNotify('success', `ERP sync processed (${res.data?.syncedCount ?? 0} invoice(s)).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'ERP sync failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S14 Commercial Billing, Metering & Stripe Integration"
        title="Billing, Entitlements & Stripe Gateway"
        subtitle="Manage SKU entitlements, AES-GCM encrypted Stripe credentials, metered invoices, and automated ERP ledger webhooks."
      />
      <SubNavTabs
        activeTo="/settings/billing"
        tabs={[
          { to: '/settings/billing', label: 'Billing & Stripe' },
          { to: '/settings/admin-suite', label: 'Admin Suite & OSCAL' },
        ]}
      />

      <div className="mb-6 grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Subscription & SKU Entitlement</h2>
          <form onSubmit={saveSubscription} className="space-y-3">
            <div>
              <label htmlFor="billSku" className="mb-1 block text-xs font-semibold text-slate-700">Plan SKU</label>
              <select aria-label="billSku" id="billSku" value={skuCode} onChange={(e) => { dirtyRef.current = true; setSkuCode(e.target.value); }} className={INPUT_CLS}>
                {plans.map((p) => {
                  const code = String(p.skuCode);
                  const usd = Number(p.monthlyOrBaseUsd ?? 0).toLocaleString();
                  const unit = code === 'SKU-ASSESS' ? '14d base' : 'mo base';
                  return (
                    <option key={code} value={code}>
                      {code} (${usd}/{unit}) · {String(p.name || '')}
                    </option>
                  );
                })}
              </select>
            </div>
            <div>
              <label htmlFor="billEdition" className="mb-1 block text-xs font-semibold text-slate-700">Deployment Edition</label>
              <select aria-label="billEdition" id="billEdition" value={editionCode} onChange={(e) => { dirtyRef.current = true; setEditionCode(e.target.value); }} className={INPUT_CLS}>
                <option value="ED-SAAS-MT">ED-SAAS-MT (Multi-Tenant SaaS)</option>
                <option value="ED-SAAS-DED">ED-SAAS-DED (Dedicated SaaS)</option>
                <option value="ED-CUST-CLOUD">ED-CUST-CLOUD (Customer Cloud VPC/Helm)</option>
                <option value="ED-REG-BOUNDARY">ED-REG-BOUNDARY (Regulated Air-Gap / FIPS)</option>
              </select>
            </div>
            <div>
              <label htmlFor="billEmail" className="mb-1 block text-xs font-semibold text-slate-700">Finance Billing Email</label>
              <input aria-label="billEmail" id="billEmail" type="email" value={billEmail} onChange={(e) => { dirtyRef.current = true; setBillEmail(e.target.value); }} placeholder="e.g. finance@company.com" className={INPUT_CLS} required />
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Save Plan & Entitlement</button>
          </form>
        </Card>

        <Card className="p-5">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-display text-base font-bold text-slate-950">Encrypted Stripe Gateway Keys</h2>
            <Pill tone={stripeMode === 'STRIPE_LIVE' ? 'emerald' : stripeMode === 'STRIPE_TEST' ? 'cobalt' : 'slate'}>
              {String(gateway.stripeMode || stripeMode)}
            </Pill>
          </div>
          <form onSubmit={saveStripeKeys} className="space-y-2.5 text-xs">
            <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
              <div>
                <label htmlFor="stripeMode" className="mb-1 block font-semibold text-slate-700">Gateway Mode</label>
                <select aria-label="stripeMode" id="stripeMode" value={stripeMode} onChange={(e) => setStripeMode(e.target.value)} className={INPUT_CLS}>
                  <option value="SANDBOX_SIMULATION">SANDBOX_SIMULATION</option>
                  <option value="STRIPE_TEST">STRIPE_TEST</option>
                  <option value="STRIPE_LIVE">STRIPE_LIVE</option>
                </select>
              </div>
              <Field label="Checkout Redirect Base URL" htmlFor="publicBaseUrl">
                <input id="publicBaseUrl" aria-label="Checkout Redirect Base URL" value={publicBaseUrl} onChange={(e) => { dirtyRef.current = true; setPublicBaseUrl(e.target.value); }} placeholder="http://localhost:8080" className={INPUT_CLS} />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-2.5">
              <Field label="Stripe Test Secret Key" htmlFor="testApiKey">
                <input aria-label="sk_test_..." id="testApiKey" type="password" placeholder="sk_test_..." value={testApiKey} onChange={(e) => setTestApiKey(e.target.value)} className={INPUT_CLS} />
              </Field>
              <Field label="Test Webhook Signing Secret" htmlFor="testWebhookSecret">
                <input aria-label="whsec_test_..." id="testWebhookSecret" type="password" placeholder="whsec_test_..." value={testWebhookSecret} onChange={(e) => setTestWebhookSecret(e.target.value)} className={INPUT_CLS} />
              </Field>
            </div>
            {(gateway.testApiKeyHint || gateway.testApiKeyMasked) && (
              <div className="font-mono-code text-emerald-700">Saved: {String(gateway.testApiKeyHint || gateway.testApiKeyMasked)}</div>
            )}
            <div className="grid grid-cols-2 gap-2.5">
              <Field label="Stripe Live Secret Key" htmlFor="liveApiKey">
                <input id="liveApiKey" aria-label="Stripe Live API Key" type="password" placeholder="sk_live_..." value={liveApiKey} onChange={(e) => setLiveApiKey(e.target.value)} className={INPUT_CLS} />
              </Field>
              <Field label="Live Webhook Signing Secret" htmlFor="liveWebhookSecret">
                <input id="liveWebhookSecret" aria-label="Stripe Live Webhook Secret" type="password" placeholder="whsec_live_..." value={liveWebhookSecret} onChange={(e) => setLiveWebhookSecret(e.target.value)} className={INPUT_CLS} />
              </Field>
            </div>
            {(gateway.liveApiKeyHint || gateway.liveApiKeyMasked) && (
              <div className="font-mono-code text-emerald-700">Saved: {String(gateway.liveApiKeyHint || gateway.liveApiKeyMasked)}</div>
            )}
            <div className="flex flex-wrap gap-4 pt-1">
              <label className="flex items-center gap-1.5">
                <input id="clearTestSecrets" type="checkbox" checked={clearTestSecrets} onChange={(e) => setClearTestSecrets(e.target.checked)} /> Clear Test Keys
              </label>
              <label className="flex items-center gap-1.5">
                <input id="clearLiveSecrets" type="checkbox" checked={clearLiveSecrets} onChange={(e) => setClearLiveSecrets(e.target.checked)} /> Clear Live Keys
              </label>
            </div>
            <button type="submit" className={`${BTN_EMERALD} w-full`}>Save Stripe Gateway Keys</button>
          </form>
        </Card>
      </div>

      <Card className="p-5">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-display text-base font-bold text-slate-950">Invoices & ERP Sync ({invoices.length})</h2>
          <div className="flex flex-wrap gap-2">
            <button type="button" onClick={generateInvoice} className={BTN_PRIMARY}>Generate New Usage Invoice</button>
            <button type="button" onClick={pushErp} className={BTN_SECONDARY}>
              <RefreshCw className="h-3.5 w-3.5" /> Push Unsynced Invoices to ERP Webhook
            </button>
          </div>
        </div>
        {invoices.length === 0 ? (
          <EmptyState title="No Usage Invoices Generated" description="Generate a metered invoice above to test Stripe checkout or ERP webhook export." />
        ) : (
          <div className="space-y-2 text-xs">
            {invoices.map((inv) => {
              const st = String(inv.invoiceStatus || inv.status || 'ISSUED');
              return (
                <div key={String(inv.invoiceId)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3">
                  <div>
                    <span className="font-bold text-slate-950">{String(inv.invoiceNumber)}</span> · {formatUsd(inv.totalUsd)} USD ·{' '}
                    <Pill tone={riskTone(st)}>{st}</Pill>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {inv.stripeSessionId && (
                      <span className="font-mono-code rounded border border-slate-200 bg-slate-50 px-2 py-0.5 text-[10.5px] text-slate-700">
                        {String(inv.stripeSessionId)}
                      </span>
                    )}
                    {inv.checkoutUrl && st !== 'PAID' && (
                      <a
                        href={String(inv.checkoutUrl)}
                        target="_blank"
                        rel="noopener noreferrer"
                        className={BTN_PRIMARY}
                      >
                        Open Stripe Checkout ↗
                      </a>
                    )}
                    {st !== 'PAID' && (
                      <button type="button" onClick={() => createStripeCheckout(String(inv.invoiceId))} className={BTN_SECONDARY}>
                        Create Stripe Checkout
                      </button>
                    )}
                    {st !== 'PAID' && (
                      <button type="button" onClick={() => markPaid(String(inv.invoiceId))} className={BTN_EMERALD}>
                        <CheckCircle2 className="h-3.5 w-3.5" /> Mark Paid (Sandbox)
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </Card>
    </div>
  );
}

export function AdminSuitePage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const engagements: any[] = data.engagements || [];
  const metering: any[] = data.metering || [];
  const pilots: any[] = data.pilots || [];
  const sectorTemplates: any[] = data.sectorTemplates || [];
  const currentSector = data.sectorProfile || {};
  const [selectedSector, setSelectedSector] = useState(String(currentSector.sectorCode || 'GENERAL_ENTERPRISE'));
  useEffect(() => {
    if (currentSector.sectorCode) {
      setSelectedSector(String(currentSector.sectorCode));
    }
  }, [currentSector.sectorCode]);
  const [engAccount, setEngAccount] = useState('');
  const [targetSegment, setTargetSegment] = useState('');
  const [buyerName, setBuyerName] = useState('');
  const [championName, setChampionName] = useState('');
  const [fundedProblem, setFundedProblem] = useState('');
  const [criticalJourneyName, setCriticalJourneyName] = useState('');
  const [contractedRevenueUsd, setContractedRevenueUsd] = useState('');
  const [raciOwner, setRaciOwner] = useState(String(bootstrap.actorName || ''));
  const [raciDependency, setRaciDependency] = useState('');
  const [raciAccess, setRaciAccess] = useState('');
  const [raciEvidence, setRaciEvidence] = useState('');
  const [raciValidation, setRaciValidation] = useState('');
  const [raciApproval, setRaciApproval] = useState('');

  const STAGE_NEXT: Record<string, string> = {
    QUALIFIED: 'ONBOARDING',
    ONBOARDING: 'ACTIVE',
    ACTIVE: 'QVR_SCHEDULED',
    QVR_SCHEDULED: 'RENEWAL_REVIEW',
  };

  async function saveSectorProfile(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePut('/v1/sectors/profile', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      sectorCode: selectedSector,
    });
    if (res.ok) {
      onNotify('success', `Active Sector Profile updated to ${selectedSector} (Max Autonomy L${res.data?.maxAutonomyLevel ?? 3}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to update sector profile');
    }
  }

  async function addEngagement(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/reporting/engagements', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      accountName: engAccount,
      targetSegment,
      buyerName,
      championName,
      fundedProblem,
      criticalJourneyName,
      currentTools: 'AWS/GCP, OTel, Terraform',
      securityBlockers: 'Read-only IAM external-id handshake',
      raciOwner,
      raciDependency,
      raciAccess,
      raciEvidence,
      raciValidation,
      raciApproval,
      laborHours: 32,
      laborCostUsd: 4800,
      partnerCostUsd: 0,
      contractedRevenueUsd: Number(contractedRevenueUsd) || 95000,
    });
    if (res.ok) {
      onNotify('success', `Saved commercial engagement & 6-role RACI for ${engAccount}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to save engagement');
    }
  }

  async function advanceStage(engagementId: string, targetStage: string) {
    const res = await edgePost(
      `/v1/reporting/engagements/${engagementId}/advance?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}&targetStage=${encodeURIComponent(targetStage)}`,
      {},
    );
    if (res.ok) {
      onNotify('success', `Engagement advanced to ${targetStage}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to advance engagement stage');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Enterprise FinOps, 6-Role RACI & OSCAL Compliance"
        title="Admin Suite, Commercial Lifecycle & OSCAL 1.1.2"
        subtitle="Track qualified engagements, 6-role onboarding RACI accountability, metered footprint, ERP P&L CSV reconciliation, and NIST OSCAL 1.1.2 System Security Plan bundles."
        actions={
          <>
            <a href="/settings/admin-suite/erp-export" className={BTN_SECONDARY}>
              <Download className="h-3.5 w-3.5" /> Download ERP P&amp;L CSV
            </a>
            <a href="/settings/admin-suite/oscal-ssp" className={BTN_PRIMARY}>
              <Download className="h-3.5 w-3.5" /> Download OSCAL 1.1.2 SSP
            </a>
          </>
        }
      />
      <SubNavTabs
        activeTo="/settings/admin-suite"
        tabs={[
          { to: '/settings/billing', label: 'Billing & Stripe' },
          { to: '/settings/admin-suite', label: 'Admin Suite & OSCAL' },
        ]}
      />
      <div className="mb-5 grid gap-4 sm:grid-cols-3">
        <Card className="p-4 text-xs">
          <div className="font-semibold text-slate-500">Tracked Engagements</div>
          <div className="mt-1 text-lg font-bold text-slate-950">{engagements.length}</div>
        </Card>
        <Card className="p-4 text-xs">
          <div className="font-semibold text-slate-500">Auto-Metered Footprint Events</div>
          <div className="mt-1 text-lg font-bold text-slate-950">{metering.length}</div>
        </Card>
        <Card className="p-4 text-xs">
          <div className="font-semibold text-slate-500">Scoped Commercial Pilots</div>
          <div className="mt-1 text-lg font-bold text-slate-950">{pilots.length}</div>
        </Card>
      </div>

      <Card className="mb-6 p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="font-display text-base font-bold text-slate-950">
              Active Critical Sector Profile &amp; Autonomy Ceiling (NJBEI 6-Sector Governance)
            </h2>
            <p className="mt-1 text-xs text-slate-600">
              Bound Sector: <strong className="text-slate-950">{String(currentSector.displayName || currentSector.sectorCode || 'General Enterprise')}</strong> · Max Autonomy Level <strong className="text-slate-950">L{String(currentSector.maxAutonomyLevel ?? 3)}</strong> · Dual Approval <strong className="text-slate-950">{currentSector.requiresDualApproval === false ? 'OPTIONAL' : 'MANDATORY'}</strong>
              {currentSector.updatedBy === 'default' && ' (Default Fallback Template — save below to bind tenant profile)'}
            </p>
          </div>
          <form onSubmit={saveSectorProfile} className="flex flex-wrap items-center gap-2">
            <select
              aria-label="Critical Sector Profile"
              value={selectedSector}
              onChange={(e) => setSelectedSector(e.target.value)}
              className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-900"
            >
              {(sectorTemplates.length > 0
                ? sectorTemplates
                : [
                    { sectorCode: 'FINANCIAL_SERVICES', displayName: 'Financial Services', maxAutonomyLevel: 3 },
                    { sectorCode: 'HEALTHCARE', displayName: 'Healthcare', maxAutonomyLevel: 2 },
                    { sectorCode: 'GOVERNMENT', displayName: 'Government Infrastructure', maxAutonomyLevel: 2 },
                    { sectorCode: 'TELECOMMUNICATIONS', displayName: 'Telecommunications', maxAutonomyLevel: 3 },
                    { sectorCode: 'ENERGY_INDUSTRIAL', displayName: 'Energy & Industrial', maxAutonomyLevel: 2 },
                    { sectorCode: 'GENERAL_ENTERPRISE', displayName: 'General Enterprise Cloud', maxAutonomyLevel: 3 },
                  ]
              ).map((t: any) => (
                <option key={String(t.sectorCode)} value={String(t.sectorCode)}>
                  {String(t.displayName || t.sectorCode)} (Max L{String(t.maxAutonomyLevel ?? 3)})
                </option>
              ))}
            </select>
            <button type="submit" className={BTN_PRIMARY}>
              Bind Sector Profile
            </button>
          </form>
        </div>
      </Card>
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Add Commercial Engagement &amp; RACI</h2>
          <form onSubmit={addEngagement} className="space-y-2.5 text-xs">
            <Field label="Enterprise Account Name" htmlFor="engAccount">
              <input id="engAccount" aria-label="Enterprise Account Name" value={engAccount} onChange={(e) => setEngAccount(e.target.value)} placeholder="e.g. Northbridge Clearing Corp" className={INPUT_CLS} required />
            </Field>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Segment / Regulation" htmlFor="engSegment">
                <input id="engSegment" value={targetSegment} onChange={(e) => setTargetSegment(e.target.value)} placeholder="e.g. Financial Services · EU DORA" className={INPUT_CLS} required />
              </Field>
              <Field label="Critical Journey" htmlFor="engJourney">
                <input id="engJourney" value={criticalJourneyName} onChange={(e) => setCriticalJourneyName(e.target.value)} placeholder="e.g. Instant Settlement" className={INPUT_CLS} required />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Executive Buyer" htmlFor="engBuyer">
                <input id="engBuyer" value={buyerName} onChange={(e) => setBuyerName(e.target.value)} placeholder="e.g. Claire Vance (VP Resilience)" className={INPUT_CLS} required />
              </Field>
              <Field label="Champion" htmlFor="engChampion">
                <input id="engChampion" value={championName} onChange={(e) => setChampionName(e.target.value)} placeholder="e.g. Marcus Silva (Principal SRE)" className={INPUT_CLS} required />
              </Field>
            </div>
            <Field label="Funded Problem" htmlFor="engProblem">
              <input id="engProblem" value={fundedProblem} onChange={(e) => setFundedProblem(e.target.value)} placeholder="e.g. Eliminate multi-cloud shared SPOFs and automate DORA proof" className={INPUT_CLS} required />
            </Field>
            <div className="grid grid-cols-3 gap-2">
              <Field label="ARR (USD)" htmlFor="engArr">
                <input id="engArr" type="number" min="0" value={contractedRevenueUsd} onChange={(e) => setContractedRevenueUsd(e.target.value)} placeholder="e.g. 95000" className={INPUT_CLS} required />
              </Field>
              <Field label="RACI Owner" htmlFor="raciOwner">
                <input id="raciOwner" value={raciOwner} onChange={(e) => setRaciOwner(e.target.value)} placeholder="e.g. Account Lead" className={INPUT_CLS} required />
              </Field>
              <Field label="RACI Approver" htmlFor="raciApproval">
                <input id="raciApproval" value={raciApproval} onChange={(e) => setRaciApproval(e.target.value)} placeholder="e.g. S10 Two-Person Approver" className={INPUT_CLS} required />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Dependency Steward" htmlFor="raciDependency">
                <input id="raciDependency" value={raciDependency} onChange={(e) => setRaciDependency(e.target.value)} placeholder="e.g. S02/S06 Graph Steward" className={INPUT_CLS} required />
              </Field>
              <Field label="Access Admin" htmlFor="raciAccess">
                <input id="raciAccess" value={raciAccess} onChange={(e) => setRaciAccess(e.target.value)} placeholder="e.g. S01 Security Admin" className={INPUT_CLS} required />
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Evidence Lead" htmlFor="raciEvidence">
                <input id="raciEvidence" value={raciEvidence} onChange={(e) => setRaciEvidence(e.target.value)} placeholder="e.g. S04 WORM Evidence Lead" className={INPUT_CLS} required />
              </Field>
              <Field label="Validation Reviewer" htmlFor="raciValidation">
                <input id="raciValidation" value={raciValidation} onChange={(e) => setRaciValidation(e.target.value)} placeholder="e.g. S07 Independent Reviewer" className={INPUT_CLS} required />
              </Field>
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Save Engagement &amp; 6-Role RACI</button>
          </form>
        </Card>
        <Card className="min-w-0 p-5 lg:col-span-7">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Commercial Engagements &amp; Value Lifecycle ({engagements.length})</h2>
          {engagements.length === 0 ? (
            <EmptyState title="No Commercial Engagements Logged" description="Customer rollout stages, 6-role RACI accountability, and FinOps margin entries appear here." />
          ) : (
            <div className="space-y-3 text-xs">
              {engagements.map((eng, i) => {
                const st = String(eng.onboardingStage || 'QUALIFIED');
                const nextSt = STAGE_NEXT[st];
                return (
                  <div key={String(eng.engagementId || i)} className="rounded-xl border border-slate-200 p-3.5">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="font-bold text-slate-950">{String(eng.accountName)}</div>
                        <div className="text-[11px] text-slate-600">
                          Journey: <strong>{String(eng.criticalJourneyName || '--')}</strong> · Buyer: {String(eng.buyerName || '--')}
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <Pill tone="cobalt">{formatEnumLabel(st)}</Pill>
                        {nextSt && (
                          <button type="button" onClick={() => advanceStage(String(eng.engagementId), nextSt)} className={BTN_SECONDARY}>
                            Advance → {formatEnumLabel(nextSt)}
                          </button>
                        )}
                      </div>
                    </div>
                    <div className="mt-2 text-slate-700">{String(eng.fundedProblem || '')}</div>
                    <div className="mt-2 flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-2 text-[11px] text-slate-600">
                      <span>RACI: {String(eng.raciOwner)} · {String(eng.raciApproval)}</span>
                      <span className="font-mono-code font-semibold text-slate-900">
                        ARR {formatUsd(eng.contractedRevenueUsd)} · Margin {formatUsd(eng.netMarginUsd)}
                      </span>
                    </div>
                  </div>
                );
              })}
              <RawJsonToggle label="View Engagement & FinOps JSON" data={engagements} />
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
