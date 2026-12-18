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
  BootstrapData,
  createEnvironment,
  edgePost,
  formatIso,
  riskTone,
} from '../lib/api';
import {
  BTN_EMERALD,
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  EmptyState,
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
          note={`${services.length} registered services · ${journeys.length} journeys`}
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
        <Card className="p-5 lg:col-span-7">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="font-display text-base font-bold text-slate-950">Recent Policy Proposals</h2>
            <Link to="/control/approvals" className="text-xs font-semibold text-emerald-700 hover:underline">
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
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">Service</th>
                    <th className="py-2 pr-3">Action</th>
                    <th className="py-2 pr-3">Outcome</th>
                    <th className="py-2">Approval</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {proposals.slice(0, 6).map((p) => (
                    <tr key={String(p.proposalId)}>
                      <td className="font-mono-code py-2.5 pr-3 text-slate-900">{String(p.serviceCanonicalId)}</td>
                      <td className="py-2.5 pr-3 font-medium">{String(p.actionType)}</td>
                      <td className="py-2.5 pr-3">
                        <Pill tone={riskTone(p.policyOutcome)}>{String(p.policyOutcome)}</Pill>
                      </td>
                      <td className="py-2.5">
                        <Pill tone={riskTone(p.approvalStatus)}>{String(p.approvalStatus)}</Pill>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>

        <Card className="p-5 lg:col-span-5">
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

  const conns: any[] = data.connections || [];
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const assessments: any[] = data.assessments || [];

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
    const svcRes = await edgePost('/v1/services', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      canonicalId: `urn:uacrf:svc:${svcName.toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`,
      name: svcName,
      domain: 'Payments',
      criticality: 'P1',
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());

    if (!svcRes.ok && svcRes.status !== 409) {
      onNotify('error', svcRes.error || 'Service registration failed');
      return;
    }

    const jRes = await edgePost('/v1/customer-journeys', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      name: jrnName,
      criticality: 'P1',
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());

    if (jRes.ok) {
      onNotify('success', `Registered journey "${jrnName}" and linked service baseline.`);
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

  return (
    <div>
      <PageHeader
        eyebrow="Guided Onboarding"
        title="Platform Setup Wizard"
        subtitle="Isolate a clean workspace, attach read-only cloud connectors, map critical journeys, and certify resilience objectives before automated execution."
      />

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

      <div className="grid gap-6 lg:grid-cols-3">
        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">1. Create Isolated Environment</h3>
          <p className="mb-4 text-xs text-slate-600">
            Separate staging, sandbox, and live production blast boundaries cleanly.
          </p>
          <form onSubmit={handleCreateEnv} className="space-y-3">
            <div>
              <label htmlFor="newEnvName" className="mb-1 block text-xs font-semibold text-slate-700">Environment Name</label>
              <input aria-label="newEnvName"
                id="newEnvName"
                required
                value={envName}
                onChange={(e) => setEnvName(e.target.value)}
                placeholder="DORA Validation Staging"
                className={INPUT_CLS}
              />
            </div>
            <div>
              <label htmlFor="newEnvClass" className="mb-1 block text-xs font-semibold text-slate-700">Classification</label>
              <select aria-label="newEnvClass" id="newEnvClass" value={envClass} onChange={(e) => setEnvClass(e.target.value)} className={INPUT_CLS}>
                <option value="SANDBOX">SANDBOX</option>
                <option value="STAGING">STAGING</option>
                <option value="PRODUCTION">PRODUCTION</option>
                <option value="REGULATED">REGULATED</option>
              </select>
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <Plus className="h-3.5 w-3.5" /> Create & Switch Workspace
            </button>
          </form>
        </Card>

        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">2. Attach Read-Only Cloud Feed</h3>
          <p className="mb-4 text-xs text-slate-600">
            S03 discovery never receives write credentials—strictly read-only observation.
          </p>
          <form onSubmit={handleConnectCloud} className="space-y-3">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Connection Name</label>
              <input aria-label="connName" value={connName} onChange={(e) => setConnName(e.target.value)} className={INPUT_CLS} required />
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Provider</label>
                <select aria-label="provider" value={provider} onChange={(e) => setProvider(e.target.value)} className={INPUT_CLS}>
                  <option value="AWS">AWS</option>
                  <option value="GCP">GCP</option>
                  <option value="AZURE">Azure</option>
                  <option value="OCI">OCI</option>
                  <option value="KUBERNETES">Kubernetes</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Account / Project</label>
                <input aria-label="extAcct" value={extAcct} onChange={(e) => setExtAcct(e.target.value)} className={INPUT_CLS} />
              </div>
            </div>
            <button type="submit" className={`${BTN_EMERALD} w-full`}>
              Connect Read-Only Feed
            </button>
          </form>
        </Card>

        <Card className="p-5">
          <h3 className="font-display mb-2 text-sm font-bold text-slate-950">3. Baseline Service & Journey</h3>
          <p className="mb-4 text-xs text-slate-600">
            Register an owner-backed service and critical business journey for Zero-Assumption evaluation.
          </p>
          <form onSubmit={handleQuickJourney} className="space-y-3">
            <div>
              <label htmlFor="wizSector" className="mb-1 block text-xs font-semibold text-slate-700">Sector Compliance Profile</label>
              <select aria-label="wizSector" id="wizSector" value={wizSector} onChange={(e) => setWizSector(e.target.value)} className={INPUT_CLS}>
                <option value="FINANCIAL_SERVICES">Financial Services (DORA / PCI)</option>
                <option value="HEALTHCARE">Healthcare (HIPAA)</option>
                <option value="PUBLIC_SECTOR">Public Sector (FedRAMP / OSCAL)</option>
                <option value="DIGITAL_COMMERCE">Digital Commerce</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Service Name</label>
              <input aria-label="svcName" value={svcName} onChange={(e) => setSvcName(e.target.value)} className={INPUT_CLS} required />
            </div>
            <div>
              <label htmlFor="wizJourneyName" className="mb-1 block text-xs font-semibold text-slate-700">Critical Journey Name</label>
              <input aria-label="wizJourneyName" id="wizJourneyName" value={jrnName} onChange={(e) => setJrnName(e.target.value)} className={INPUT_CLS} required />
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              Register Baseline Service & Journey
            </button>
          </form>
        </Card>
      </div>
    </div>
  );
}
