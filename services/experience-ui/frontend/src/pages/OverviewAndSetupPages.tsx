import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  ArrowRight,
  CheckCircle2,
  Cloud,
  FileCheck2,
  Plus,
  RotateCcw,
  ServerCog,
  ShieldCheck,
} from 'lucide-react';
import {
  applyCustomSandboxTopology,
  applySandboxSample,
  BootstrapData,
  createEnvironment,
  edgePost,
  edgePut,
  formatEnumLabel,
  formatIso,
  plural,
  purgeSandboxWorkspace,
  riskTone,
  shortUrn,
} from '../lib/api';
import {
  BTN_DANGER,
  BTN_EMERALD,
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  ConfirmDialog,
  EmptyState,
  Field,
  INPUT_CLS,
  KpiTile,
  PageHeader,
  Pill,
} from '../components/UiPrimitives';

export interface PageProps {
  bootstrap: BootstrapData;
  data: Record<string, any>;
  onRefresh: () => void;
  onBootstrapChange: (b: BootstrapData) => void;
  onNotify: (tone: 'success' | 'error' | 'info', msg: string) => void;
}

export function OverviewPage({ bootstrap, data }: PageProps) {
  const evals: any[] = data.evaluations || [];
  const conns: any[] = data.connections || [];
  const proposals: any[] = data.proposals || [];
  const assessments: any[] = data.assessments || [];
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const executions: any[] = data.executions || [];

  const firstEval = evals[0] || null;
  const pendingProposals = proposals.filter((p) => p.approvalStatus === 'PENDING_APPROVAL');
  const envName = String(bootstrap.activeEnvironment?.name || 'Workspace');

  return (
    <div>
      <PageHeader
        eyebrow={`Control Plane Overview · ${envName}`}
        title="Unified Adaptive Cloud Resilience"
        subtitle="Real-time Zero-Assumption control state across connected clouds, 9-domain failover path proofs, two-person approval gates, and reversible recovery workflows."
        actions={
          <>
            <Link to="/setup" className={BTN_SECONDARY}>
              Setup Wizard
            </Link>
            <Link to="/control" className={BTN_PRIMARY}>
              Open Live Control <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </>
        }
      />

      <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <KpiTile
          label="Control State"
          value={firstEval ? String(firstEval.riskState) : 'UNKNOWN'}
          note={firstEval ? `Observed SLI: ${firstEval.observedSliValue ?? '--'}` : 'Zero-Assumption: awaiting telemetry'}
          tone={riskTone(firstEval?.riskState)}
          icon={<Activity className="h-4 w-4" />}
        />
        <KpiTile
          label="Connected Feeds"
          value={conns.length}
          note={`${plural(services.length, 'registered service')} · ${plural(journeys.length, 'journey')}`}
          tone={conns.length > 0 ? 'emerald' : 'slate'}
          icon={<Cloud className="h-4 w-4" />}
        />
        <KpiTile
          label="Pending Approvals"
          value={pendingProposals.length}
          note={`${proposals.length} total policy proposals (P1–P7)`}
          tone={pendingProposals.length > 0 ? 'amber' : 'emerald'}
          icon={<ShieldCheck className="h-4 w-4" />}
        />
        <KpiTile
          label="Assessments & Recoveries"
          value={`${assessments.length} / ${executions.length}`}
          note="P1 signed reports / S11 recovery runs"
          tone="cobalt"
          icon={<FileCheck2 className="h-4 w-4" />}
        />
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-7">
          <div className="mb-4 flex items-center justify-between gap-2">
            <h2 className="font-display text-base font-bold text-slate-950">Recent Policy Proposals</h2>
            <Link to="/control/approvals" className="shrink-0 text-xs font-semibold text-emerald-700 hover:underline">
              Review Approval Inbox →
            </Link>
          </div>
          {proposals.length === 0 ? (
            <EmptyState
              title="No Policy Proposals in This Environment"
              description="Evaluate live telemetry on Control or run an outage drill to generate P1–P7 recovery proposals."
              action={
                <Link to="/control" className={BTN_PRIMARY}>
                  Go to Live Control
                </Link>
              }
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[460px] text-left text-xs">
                <thead className="border-b border-slate-200 text-slate-500">
                  <tr>
                    <th className="py-2 pr-3 font-semibold">Service</th>
                    <th className="py-2 pr-3 font-semibold">Action</th>
                    <th className="py-2 pr-3 font-semibold">Outcome</th>
                    <th className="py-2 font-semibold">Approval</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {proposals.slice(0, 6).map((p) => (
                    <tr key={String(p.proposalId)}>
                      <td className="py-2.5 pr-3 font-medium text-slate-900" title={String(p.serviceCanonicalId)}>
                        <div className="max-w-[140px] truncate font-mono-code text-[11px]">
                          {shortUrn(p.serviceCanonicalId)}
                        </div>
                      </td>
                      <td className="py-2.5 pr-3 font-medium text-slate-800" title={String(p.actionType)}>
                        {formatEnumLabel(p.actionType)}
                      </td>
                      <td className="py-2.5 pr-3 whitespace-nowrap">
                        <Pill tone={riskTone(p.policyOutcome)}>{formatEnumLabel(p.policyOutcome)}</Pill>
                      </td>
                      <td className="py-2.5 whitespace-nowrap">
                        <Pill tone={riskTone(p.approvalStatus)}>{formatEnumLabel(p.approvalStatus)}</Pill>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>

        <Card className="min-w-0 p-5 lg:col-span-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Quick Operator Workflows</h2>
          <div className="space-y-2.5 text-xs">
            {[
              { to: '/settings/connections', label: 'Connect Cloud / Prometheus / PagerDuty', icon: Cloud },
              { to: '/services', label: 'Review Cloud Service Promotion Inbox', icon: ServerCog },
              { to: '/dependencies', label: 'Inspect 9-Domain Dependency Topology', icon: Activity },
              { to: '/recover', label: 'Manage Recovery HITL & Global Kill Switch', icon: RotateCcw },
            ].map((item) => {
              const Icon = item.icon;
              return (
                <Link
                  key={item.to}
                  to={item.to}
                  className="flex items-center justify-between rounded-xl border border-slate-200 px-3.5 py-2.5 font-medium text-slate-800 transition hover:border-emerald-300 hover:bg-emerald-50/40"
                >
                  <span className="flex items-center gap-2.5">
                    <Icon className="h-4 w-4 text-emerald-700" />
                    {item.label}
                  </span>
                  <ArrowRight className="h-3.5 w-3.5 text-slate-400" />
                </Link>
              );
            })}
          </div>
          {executions.length > 0 && (
            <div className="mt-4 border-t border-slate-200 pt-3 text-xs text-slate-600">
              Latest recovery run: <span className="font-semibold text-slate-900">{String(executions[0].executionStatus)}</span>{' '}
              ({formatIso(executions[0].startedAt)})
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function SetupWizardPage({ bootstrap, data, onRefresh, onBootstrapChange, onNotify }: PageProps) {
  const [envName, setEnvName] = useState('');
  const [envClass, setEnvClass] = useState('STAGING');
  const [connName, setConnName] = useState('AWS Prod Read-Only');
  const [provider, setProvider] = useState('AWS');
  const [extAcct, setExtAcct] = useState('123456789012');
  const [wizSector, setWizSector] = useState('FINANCIAL_SERVICES');
  const [svcName, setSvcName] = useState('payments-gateway');
  const [jrnName, setJrnName] = useState('Instant Settlement');
  const [assessScenario, setAssessScenario] = useState('us-east-1 Control-Plane Loss');
  const [selectedSample, setSelectedSample] = useState('gcp-boutique');
  const [sampleBusy, setSampleBusy] = useState(false);
  const [confirmPurgeOpen, setConfirmPurgeOpen] = useState(false);
  const [cfgAws, setCfgAws] = useState(true);
  const [cfgGcp, setCfgGcp] = useState(true);
  const [cfgAzure, setCfgAzure] = useState(false);
  const [cfgOci, setCfgOci] = useState(false);
  const [cfgK8sDb, setCfgK8sDb] = useState(true);
  const [cfgSharedKms, setCfgSharedKms] = useState(true);
  const [cfgSharedIdp, setCfgSharedIdp] = useState(false);
  const [cfgSharedDns, setCfgSharedDns] = useState(false);
  const [cfgSliPct, setCfgSliPct] = useState('99.6');
  const [customResult, setCustomResult] = useState<Record<string, any> | null>(null);

  const conns: any[] = data.connections || [];
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const assessments: any[] = data.assessments || [];
  const samples: any[] = data.samples || [];

  const activeEnv = bootstrap.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'REGULATED',
  );

  async function handleApplySample(e?: React.FormEvent) {
    if (e) e.preventDefault();
    setSampleBusy(true);
    const res = await applySandboxSample(selectedSample);
    setSampleBusy(false);
    if (res.ok) {
      onNotify(
        'success',
        `Loaded sample "${res.data?.title || selectedSample}" (${res.data?.servicesCreated ?? 0} services & multi-tier graph).`,
      );
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to apply sample application');
    }
  }

  async function handlePurgeSandbox() {
    setSampleBusy(true);
    const res = await purgeSandboxWorkspace();
    setSampleBusy(false);
    if (res.ok) {
      setCustomResult(null);
      onNotify('success', `Workspace purged for fresh setup (${res.data?.totalDeletedRows ?? 0} rows removed).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Purge blocked on production boundary');
    }
  }

  async function handleApplyCustomTopology(e: React.FormEvent) {
    e.preventDefault();
    setSampleBusy(true);
    const res = await applyCustomSandboxTopology({
      enableAws: cfgAws,
      enableGcp: cfgGcp,
      enableAzure: cfgAzure,
      enableOci: cfgOci,
      includeK8sDb: cfgK8sDb,
      sharedKmsKey: cfgSharedKms,
      sharedIdp: cfgSharedIdp,
      sharedDns: cfgSharedDns,
      initialSliPct: Number(cfgSliPct) || 99.6,
    });
    setSampleBusy(false);
    if (res.ok) {
      setCustomResult(res.data || null);
      const cert = String(res.data?.certificationStatus || 'EVALUATED');
      onNotify(
        'success',
        `Applied custom topology (${res.data?.servicesCreated ?? 0} services, P5 Path Proof: ${cert}).`,
      );
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to apply custom sandbox settings');
    }
  }

  async function handleRunBaselineAssessment(e: React.FormEvent) {
    e.preventDefault();
    const svcTarget = String(services[0]?.canonicalId || `urn:uacrf:service:${svcName.toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`);
    const jrnTarget = String(journeys[0]?.canonicalId || svcTarget);
    const assessRes = await edgePost('/v1/assessments', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      journeyCanonicalId: jrnTarget,
      journeyName: String(journeys[0]?.name || jrnName || svcName),
      failureScenario: assessScenario,
      scopedServices: services.length > 0 ? services.map((s) => String(s.canonicalId)) : [svcTarget],
      recoveryCandidate: 'alternate-secondary-region',
      serviceOwnerId: bootstrap.actorId,
      serviceOwnerName: bootstrap.actorName,
      graphRevision: 'rev-1',
    });
    const res = await edgePost('/v1/path-certifications', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      assessmentId: assessRes.ok ? assessRes.data?.assessmentId : undefined,
      serviceCanonicalId: svcTarget,
      primaryPathId: `primary-${assessScenario.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 20)}`,
      alternatePathId: 'alternate-secondary-region',
      primaryCorrelationDomains: { REGION: 'us-east-1', ZONE: 'us-east-1a', KMS_KEY: 'kms-primary', IDP: 'idp-primary', DNS: 'dns-primary' },
      alternateCorrelationDomains: { REGION: 'us-west-2', ZONE: 'us-west-2b', KMS_KEY: 'kms-secondary', IDP: 'idp-secondary', DNS: 'dns-secondary' },
      graphRevision: 'rev-1',
    });
    if (res.ok) {
      onNotify('success', `9-domain failover path proof: ${res.data?.certificationStatus || 'CERTIFIED'}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || assessRes.error || 'Path certification failed');
    }
  }

  async function handleCreateEnv(e: React.FormEvent) {
    e.preventDefault();
    const res = await createEnvironment({ name: envName.trim(), envClass });
    if (res.ok) {
      if (res.data?.bootstrap) onBootstrapChange(res.data.bootstrap);
      onNotify('success', `Environment [${envName}] created and activated.`);
      setEnvName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to create environment');
    }
  }

  async function handleConnectCloud(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/connections', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      connectionName: connName,
      provider,
      accessLevel: 'READ_ONLY',
      externalAccountId: extAcct,
      telemetrySource: 'LIVE_ADAPTER',
      regions: 'us-east-1,us-west-2',
    });
    if (res.ok) {
      onNotify('success', `Connected ${provider} read-only source.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to connect cloud');
    }
  }

  async function handleQuickJourney(e: React.FormEvent) {
    e.preventDefault();
    const slug = svcName.toLowerCase().replace(/[^a-z0-9-]+/g, '-');
    await edgePut('/v1/sectors/profile', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      sectorCode: wizSector,
    }).catch(() => null);

    const svcRes = await edgePost('/v1/services', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      canonicalId: `urn:uacrf:service:${slug}`,
      name: svcName,
      domain: provider || 'Cloud',
      criticality: 'P1',
      ownerId: bootstrap.actorId,
      description: `Live cloud service registered via Setup Wizard (${wizSector})`,
    }, crypto.randomUUID());

    if (!svcRes.ok && svcRes.status !== 409) {
      onNotify('error', svcRes.error || 'Service registration failed');
      return;
    }

    const jRes = await edgePost('/v1/customer-journeys', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      name: jrnName,
      purpose: `Critical cloud customer journey anchoring ${svcName} (${wizSector})`,
      ownerId: bootstrap.actorId,
      operatingWindow: '24x7',
    }, crypto.randomUUID());

    if (jRes.ok) {
      onNotify('success', `Registered service "${svcName}" and journey "${jrnName}" cleanly.`);
      onRefresh();
    } else {
      onNotify('error', jRes.error || 'Journey creation failed');
    }
  }

  const steps = [
    { label: 'Environment Workspace Ready', done: Boolean(bootstrap.environmentId) },
    { label: 'Read-Only Cloud / Telemetry Feed', done: conns.length > 0 },
    { label: 'Catalog Services Registered', done: services.length > 0 },
    { label: 'Critical Customer Journeys Mapped', done: journeys.length > 0 },
    { label: 'Baseline Assessment Signed (P1)', done: assessments.length > 0 },
  ];

  const pickedSampleMeta = samples.find((s) => String(s.key) === selectedSample) || samples[0];

  return (
    <div>
      <PageHeader
        eyebrow="Guided Onboarding · Sandbox Samples & Live Cloud Setup"
        title="Platform Setup Wizard"
        subtitle="Switch between multi-cloud reference samples in Sandbox, purge workspace data for a clean slate, or onboard a real production cloud estate step by step."
        actions={
          !isProd && bootstrap.sandboxFlushEnabled ? (
            <button
              type="button"
              disabled={sampleBusy}
              onClick={() => setConfirmPurgeOpen(true)}
              className={BTN_DANGER}
            >
              Purge Sandbox for Fresh Setup
            </button>
          ) : undefined
        }
      />

      <ConfirmDialog
        open={confirmPurgeOpen}
        onOpenChange={setConfirmPurgeOpen}
        title="Purge Sandbox for Fresh Setup"
        description="Removes all sample applications, registered services, journeys, telemetry evaluations, policy proposals, and graph edges from this non-production workspace."
        confirmLabel={sampleBusy ? 'Purging...' : 'Purge Workspace'}
        danger
        onConfirm={handlePurgeSandbox}
      />

      {!isProd && bootstrap.sandboxFlushEnabled ? (
        <Card className="mb-6 border-emerald-200 bg-gradient-to-br from-white to-emerald-50/40 p-5">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-base font-bold text-slate-950">
                Sandbox Reference Sample Selector
              </h2>
              <p className="text-xs text-slate-600">
                Switch cleanly between AWS, GCP, Azure, OCI, or Northstar reference topologies—or purge to start fresh for a real cloud setup.
              </p>
            </div>
            <Pill tone="amber">SANDBOX ONLY</Pill>
          </div>
          <form onSubmit={handleApplySample} className="grid gap-4 lg:grid-cols-12 lg:items-end">
            <div className="lg:col-span-5">
              <Field label="Sample Application or Terraform Lab Profile" htmlFor="sampleAppSelect">
                <select
                  id="sampleAppSelect"
                  aria-label="Sample Application Profile"
                  value={selectedSample}
                  onChange={(e) => setSelectedSample(e.target.value)}
                  className={INPUT_CLS}
                >
                  <optgroup label="Reference Application Samples">
                    {samples
                      .filter((s) => String(s.category || 'APP_SAMPLE') !== 'TERRAFORM_LAB')
                      .map((s) => (
                        <option key={String(s.key)} value={String(s.key)}>
                          [{String(s.provider)}] {String(s.title)}
                        </option>
                      ))}
                  </optgroup>
                  <optgroup label="Terraform Multi-Cloud Lab Topologies">
                    {samples
                      .filter((s) => String(s.category) === 'TERRAFORM_LAB')
                      .map((s) => (
                        <option key={String(s.key)} value={String(s.key)}>
                          [{String(s.provider)}] {String(s.title)}
                        </option>
                      ))}
                  </optgroup>
                </select>
              </Field>
            </div>
            <div className="text-xs text-slate-600 lg:col-span-4">
              {pickedSampleMeta ? (
                <div className="rounded-lg border border-slate-200 bg-white px-3 py-2">
                  <div className="font-semibold text-slate-950">
                    {(pickedSampleMeta.services || []).length} services · {(pickedSampleMeta.dataStores || []).length} stores
                    {(pickedSampleMeta.previewConnectors || []).length > 0
                      ? ` · ${(pickedSampleMeta.previewConnectors || []).length} cloud feed(s)`
                      : ''}
                  </div>
                  <div className="mt-0.5 truncate text-[11px] text-slate-500">
                    {(pickedSampleMeta.services || []).join(', ')}
                  </div>
                  {String(pickedSampleMeta.category) === 'TERRAFORM_LAB' && (
                    <div className="mt-1 truncate text-[11px] font-medium text-emerald-800">
                      Preview of {String(pickedSampleMeta.referenceRepo)} (run run-lab.sh apply later for live clouds)
                    </div>
                  )}
                </div>
              ) : null}
            </div>
            <div className="flex gap-2 lg:col-span-3">
              <button
                type="submit"
                disabled={sampleBusy}
                className={`${BTN_EMERALD} w-full`}
              >
                {sampleBusy ? 'Applying Sample...' : 'Load Sample App'}
              </button>
            </div>
          </form>

          <form onSubmit={handleApplyCustomTopology} className="mt-5 border-t border-emerald-200/80 pt-4">
            <div className="mb-2.5 flex flex-wrap items-center justify-between gap-2">
              <div className="text-xs font-bold text-slate-950">
                Customize Sandbox Terraform &amp; SPOF Settings (See Effects Live in UACRF)
              </div>
              <span className="text-[11px] text-slate-600">
                Toggle clouds, Kubernetes/DB tier, shared SPOF traps, or initial SLI %
              </span>
            </div>
            <div className="grid gap-3 lg:grid-cols-12 lg:items-end">
              <div className="lg:col-span-4">
                <div className="mb-1 text-[11px] font-semibold text-slate-600">Enabled Clouds</div>
                <div className="flex flex-wrap gap-2 text-xs">
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium">
                    <input type="checkbox" id="cfgAws" checked={cfgAws} onChange={(e) => setCfgAws(e.target.checked)} /> AWS
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium">
                    <input type="checkbox" id="cfgGcp" checked={cfgGcp} onChange={(e) => setCfgGcp(e.target.checked)} /> GCP
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium">
                    <input type="checkbox" id="cfgAzure" checked={cfgAzure} onChange={(e) => setCfgAzure(e.target.checked)} /> Azure
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium">
                    <input type="checkbox" id="cfgOci" checked={cfgOci} onChange={(e) => setCfgOci(e.target.checked)} /> OCI
                  </label>
                </div>
              </div>
              <div className="lg:col-span-4">
                <div className="mb-1 text-[11px] font-semibold text-slate-600">Architecture &amp; Shared-Fate SPOF Traps (P5)</div>
                <div className="flex flex-wrap gap-2 text-xs">
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium">
                    <input type="checkbox" id="cfgK8sDb" checked={cfgK8sDb} onChange={(e) => setCfgK8sDb(e.target.checked)} /> K8s &amp; DB
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50/70 px-2.5 py-1.5 font-medium text-amber-950">
                    <input type="checkbox" id="cfgSharedKms" checked={cfgSharedKms} onChange={(e) => setCfgSharedKms(e.target.checked)} /> Shared KMS
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50/70 px-2.5 py-1.5 font-medium text-amber-950">
                    <input type="checkbox" id="cfgSharedIdp" checked={cfgSharedIdp} onChange={(e) => setCfgSharedIdp(e.target.checked)} /> Shared IdP
                  </label>
                  <label className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50/70 px-2.5 py-1.5 font-medium text-amber-950">
                    <input type="checkbox" id="cfgSharedDns" checked={cfgSharedDns} onChange={(e) => setCfgSharedDns(e.target.checked)} /> Shared DNS
                  </label>
                </div>
              </div>
              <div className="lg:col-span-2">
                <Field label="Initial SLI %" htmlFor="cfgSliInput">
                  <input
                    id="cfgSliInput"
                    aria-label="Initial SLI %"
                    type="number"
                    step="0.1"
                    min={0}
                    max={100}
                    value={cfgSliPct}
                    onChange={(e) => setCfgSliPct(e.target.value)}
                    className={INPUT_CLS}
                  />
                </Field>
              </div>
              <div className="lg:col-span-2">
                <button
                  id="applyCustomTopoBtn"
                  type="submit"
                  disabled={sampleBusy}
                  className={`${BTN_PRIMARY} w-full`}
                >
                  Apply Settings
                </button>
              </div>
            </div>

            {customResult && (
              <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-xs">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-slate-950">{String(customResult.title)}</span>
                  <Pill tone={customResult.certificationStatus === 'CERTIFIED' ? 'emerald' : 'rose'}>
                    P5: {String(customResult.certificationStatus || 'EVALUATED')}
                  </Pill>
                  {(customResult.sharedDomains || []).length > 0 && (
                    <span className="font-mono-code text-[11px] text-rose-700">
                      Shared SPOFs: {(customResult.sharedDomains || []).join(', ')}
                    </span>
                  )}
                </div>
                <div className="flex flex-wrap gap-2">
                  <Link to="/dependencies" className="font-semibold text-emerald-700 hover:underline">View Graph →</Link>
                  <Link to="/control" className="font-semibold text-emerald-700 hover:underline">View Control →</Link>
                  <Link to="/assess" className="font-semibold text-emerald-700 hover:underline">View P5 Report →</Link>
                </div>
              </div>
            )}
          </form>
        </Card>
      ) : (
        <Card className="mb-6 border-emerald-200 bg-emerald-50/50 p-4 text-xs text-emerald-950">
          <strong>Production Boundary Active:</strong> Sandbox sample loaders and workspace purge tools are disabled on production/regulated environments. Use Steps 2–4 below for real read-only cloud onboarding.
        </Card>
      )}

      <Card className="mb-6 p-5">
        <h2 className="font-display mb-3 text-sm font-bold text-slate-950">Readiness Checklist</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          {steps.map((s) => (
            <div
              key={s.label}
              className={`rounded-xl border p-3 text-xs ${
                s.done ? 'border-emerald-200 bg-emerald-50/70 text-emerald-950' : 'border-slate-200 bg-slate-50 text-slate-700'
              }`}
            >
              <div className="mb-1 flex items-center gap-1.5 font-semibold">
                <CheckCircle2 className={`h-3.5 w-3.5 ${s.done ? 'text-emerald-600' : 'text-slate-400'}`} />
                {s.done ? 'Complete' : 'Pending'}
              </div>
              <div>{s.label}</div>
            </div>
          ))}
        </div>
      </Card>

      <div className="grid gap-6 md:grid-cols-2">
        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">1. Create Isolated Environment</h3>
          <p className="mb-4 text-xs text-slate-600">
            Separate staging, sandbox, and live production blast boundaries cleanly.
          </p>
          <form onSubmit={handleCreateEnv} className="space-y-3">
            <Field label="Environment Name" htmlFor="newEnvName">
              <input aria-label="newEnvName"
                id="newEnvName"
                required
                value={envName}
                onChange={(e) => setEnvName(e.target.value)}
                placeholder="DORA Validation Staging"
                className={INPUT_CLS}
              />
            </Field>
            <Field label="Classification" htmlFor="newEnvClass">
              <select aria-label="newEnvClass" id="newEnvClass" value={envClass} onChange={(e) => setEnvClass(e.target.value)} className={INPUT_CLS}>
                <option value="DEV">SANDBOX (DEV)</option>
                <option value="STAGING">STAGING</option>
                <option value="PREPROD">PREPROD</option>
                <option value="PRODUCTION">PRODUCTION</option>
                <option value="REGULATED">REGULATED</option>
              </select>
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <Plus className="h-3.5 w-3.5" /> Create &amp; Switch Workspace
            </button>
          </form>
        </Card>

        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">2. Attach Read-Only Cloud Feed</h3>
          <p className="mb-4 text-xs text-slate-600">
            S03 discovery never receives write credentials—strictly read-only observation.
          </p>
          <form onSubmit={handleConnectCloud} className="space-y-3">
            <Field label="Connection Name" htmlFor="wizConnName">
              <input id="wizConnName" aria-label="connName" value={connName} onChange={(e) => setConnName(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Provider" htmlFor="wizProvider">
                <select id="wizProvider" aria-label="provider" value={provider} onChange={(e) => setProvider(e.target.value)} className={INPUT_CLS}>
                  <option value="AWS">AWS</option>
                  <option value="GCP">GCP</option>
                  <option value="AZURE">Azure</option>
                  <option value="OCI">OCI</option>
                  <option value="KUBERNETES">Kubernetes</option>
                </select>
              </Field>
              <Field label="Account / Project" htmlFor="wizExtAcct">
                <input id="wizExtAcct" aria-label="extAcct" value={extAcct} onChange={(e) => setExtAcct(e.target.value)} className={INPUT_CLS} />
              </Field>
            </div>
            <button type="submit" className={`${BTN_EMERALD} w-full`}>
              Connect Read-Only Feed
            </button>
          </form>
        </Card>

        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">3. Baseline Service &amp; Journey</h3>
          <p className="mb-4 text-xs text-slate-600">
            Register an owner-backed service and critical business journey for Zero-Assumption evaluation.
          </p>
          <form onSubmit={handleQuickJourney} className="space-y-3">
            <Field label="Sector Compliance Profile" htmlFor="wizSector">
              <select aria-label="wizSector" id="wizSector" value={wizSector} onChange={(e) => setWizSector(e.target.value)} className={INPUT_CLS}>
                <option value="FINANCIAL_SERVICES">Financial Services (DORA / PCI)</option>
                <option value="HEALTHCARE">Healthcare (HIPAA)</option>
                <option value="PUBLIC_SECTOR">Public Sector (FedRAMP / OSCAL)</option>
                <option value="DIGITAL_COMMERCE">Digital Commerce</option>
              </select>
            </Field>
            <Field label="Service Name" htmlFor="wizSvcName">
              <input id="wizSvcName" aria-label="svcName" value={svcName} onChange={(e) => setSvcName(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <Field label="Critical Journey Name" htmlFor="wizJourneyName">
              <input aria-label="wizJourneyName" id="wizJourneyName" value={jrnName} onChange={(e) => setJrnName(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              Register Baseline Service &amp; Journey
            </button>
          </form>
        </Card>

        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">4. Sign Baseline Assessment (P1)</h3>
          <p className="mb-4 text-xs text-slate-600">
            Certify primary vs. alternate failover paths across 9 shared-fate domains and seal an RS256 P1 Decision Envelope.
          </p>
          <form onSubmit={handleRunBaselineAssessment} className="space-y-3">
            <Field label="Target Journey" htmlFor="wizAssessJourney">
              <input
                id="wizAssessJourney"
                value={String(journeys[0]?.name || jrnName)}
                readOnly
                className={`${INPUT_CLS} bg-slate-50 text-slate-600`}
              />
            </Field>
            <Field label="Failure Scenario" htmlFor="wizAssessScenario">
              <input
                id="wizAssessScenario"
                value={assessScenario}
                onChange={(e) => setAssessScenario(e.target.value)}
                className={INPUT_CLS}
                required
              />
            </Field>
            <button type="submit" className={`${BTN_EMERALD} w-full`}>
              <FileCheck2 className="h-3.5 w-3.5" /> Execute Signed P1 Assessment
            </button>
          </form>
        </Card>
      </div>
    </div>
  );
}
