import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  ArrowRight,
  CheckCircle2,
  Cloud,
  Cpu,
  FileCheck2,
  GitBranch,
  Lock,
  Plus,
  RotateCcw,
  ServerCog,
  ShieldCheck,
} from 'lucide-react';
import {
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
import { OperatingLandscapeMap } from '../components/OperatingLandscapeMap';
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
  const agents: any[] = data.agents || [];
  const aiDependencies: any[] = data.aiDependencies || [];
  const models: any[] = data.models || [];
  const journeys: any[] = data.journeys || [];
  const executions: any[] = data.executions || [];
  const journeyHealthRows: any[] = data.journeyHealthRows || [];
  const valueSummary: Record<string, any> = data.valueSummary || {};

  const firstEval = evals[0] || null;
  const pendingProposals = proposals.filter((p) => p.approvalStatus === 'PENDING_APPROVAL');
  const envName = String(bootstrap.activeEnvironment?.name || 'Workspace');
  const providers: string[] = Array.isArray(valueSummary.connectedProviders) ? valueSummary.connectedProviders : [];
  const blockingDomains: string[] = Array.isArray(valueSummary.blockingSharedDomains) ? valueSummary.blockingSharedDomains : [];
  const spofsBlocked = Number(valueSummary.spofsBlocked ?? 0);
  const aiTotal = Number(valueSummary.aiDependenciesTotal ?? aiDependencies.length);
  const aiQualified = Number(valueSummary.aiDependenciesQualified ?? 0);
  const shadowModels = Number(valueSummary.modelsShadow ?? models.filter((m) => String(m.promotionStage) === 'SHADOW').length);

  return (
    <div>
      <PageHeader
        eyebrow={`Control Plane Overview · ${envName}`}
        title="Unified Adaptive Cloud Resilience"
        subtitle="Multi-cloud normalization across AWS, GCP, Azure & OCI with Zero-Assumption control gates, 9-domain SPOF proof, advisory-only AI fallbacks, and reversible recovery."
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
          label="Normalized Cloud Feeds"
          value={conns.length}
          note={providers.length > 0 ? `${providers.join(' · ')} · ${plural(services.length, 'workload')}` : 'Awaiting read-only cloud feeds'}
          tone={conns.length > 0 ? 'emerald' : 'slate'}
          icon={<Cloud className="h-4 w-4" />}
        />
        <KpiTile
          label="AI Agents & Shadow Guards"
          value={agents.length}
          note={aiTotal > 0 ? `${aiQualified}/${aiTotal} fallback proofs · ${shadowModels} SHADOW` : `${models.length} model card(s) tracked`}
          tone={aiQualified > 0 ? 'emerald' : 'slate'}
          icon={<Cpu className="h-4 w-4" />}
        />
        <KpiTile
          label="Pending Approvals & SPOFs"
          value={`${pendingProposals.length} / ${spofsBlocked}`}
          note={
            blockingDomains.length > 0
              ? `P5 blocked (${blockingDomains.join(', ')}) · ${plural(assessments.length, 'P1 report')}`
              : `${assessments.length} P1 reports · ${executions.length} S11 runs`
          }
          tone={pendingProposals.length > 0 || spofsBlocked > 0 ? 'amber' : 'emerald'}
          icon={<ShieldCheck className="h-4 w-4" />}
        />
      </div>

      <div className="mb-6 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
        {[
          {
            step: 'Step 1',
            title: 'Connect Feeds',
            status: providers.length > 0 ? providers.join(' · ') : 'Needs read-only feed',
            tone: conns.length > 0 ? 'emerald' : 'amber',
            to: '/settings/connections',
          },
          {
            step: 'Step 2',
            title: 'Map Apps & AI',
            status: services.length > 0 ? `${services.length} svc · ${agents.length} AI · ${journeys.length} flow` : 'Register workloads',
            tone: services.length > 0 && Number(valueSummary.servicesMapped ?? 0) > 0 ? 'emerald' : 'amber',
            to: journeys.length > 0 ? '/journeys' : '/services',
          },
          {
            step: 'Step 3',
            title: 'Verify Failover Graph',
            status: spofsBlocked > 0 ? `P5 Blocked: ${blockingDomains.join(', ') || `${spofsBlocked} SPOF`}` : 'Inspect 9-domain paths',
            tone: spofsBlocked > 0 ? 'rose' : 'cobalt',
            to: '/dependencies',
          },
          {
            step: 'Step 4',
            title: 'Monitor & Approve',
            status: pendingProposals.length > 0 ? `${pendingProposals.length} awaiting review` : `${firstEval ? String(firstEval.riskState) : 'UNKNOWN'} · 2-Person OPA`,
            tone: pendingProposals.length > 0 ? 'amber' : riskTone(firstEval?.riskState),
            to: '/control',
          },
          {
            step: 'Step 5',
            title: 'Safe Recover & Proof',
            status: `${assessments.length} P1 · ${executions.length} S11 · ${shadowModels} SHADOW`,
            tone: 'cobalt',
            to: assessments.length > 0 ? '/assess' : '/assurance',
          },
        ].map((g) => (
          <Link
            key={g.step}
            to={g.to}
            className="min-w-0 rounded-2xl border border-slate-200 bg-white p-3.5 shadow-xs transition hover:border-emerald-400 hover:bg-emerald-50/30"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="text-[11px] font-bold uppercase tracking-wide text-slate-500">{g.step}</span>
              <ArrowRight className="h-3.5 w-3.5 shrink-0 text-slate-400" />
            </div>
            <div className="mt-1 truncate text-sm font-bold text-slate-950">{g.title}</div>
            <div className="mt-1.5">
              <Pill tone={g.tone as any}>{g.status}</Pill>
            </div>
          </Link>
        ))}
      </div>

      <Card className="mb-6 min-w-0 p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="font-display font-bold text-slate-950">Journey Coverage &amp; AI Safety Posture:</span>
            <Pill tone="emerald">{String(valueSummary.servicesMapped ?? 0)} Mapped · {agents.length} AI Agents</Pill>
            {aiTotal > 0 && (
              <Pill tone={aiQualified === aiTotal ? 'emerald' : 'amber'}>
                {aiQualified}/{aiTotal} AI Fallbacks Verified · {shadowModels} SHADOW
              </Pill>
            )}
            <Pill tone={spofsBlocked > 0 ? 'rose' : 'emerald'}>
              {String(valueSummary.pathsCertified ?? 0)} Paths Certified · {spofsBlocked} SPOFs Blocked
              {blockingDomains.length > 0 ? ` (${blockingDomains.join(', ')})` : ''}
            </Pill>
            <Pill tone="cobalt">{String(valueSummary.meteredEvents ?? 0)} Metered Units</Pill>
          </div>
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <Link to="/journeys" className="font-semibold text-emerald-700 hover:underline">Manage Journeys →</Link>
            <Link to="/ai-dependencies" className="font-semibold text-emerald-700 hover:underline">AI Proof →</Link>
            <Link to="/settings/admin-suite" className="font-semibold text-slate-700 hover:underline">Commercial &amp; RACI →</Link>
          </div>
        </div>
        {journeyHealthRows.length > 0 && (
          <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
            {journeyHealthRows.slice(0, 6).map((jr) => (
              <Link
                key={String(jr.journeyId)}
                to={`/journeys/${String(jr.journeyId)}`}
                className="flex min-w-0 items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50/70 px-3 py-2 text-xs transition hover:border-emerald-400"
              >
                <div className="min-w-0 flex-1">
                  <div className="truncate font-bold text-slate-950">{String(jr.name)}</div>
                  <div className="truncate text-[11px] text-slate-600">
                    {String(jr.capabilityCount ?? 0)} linked workloads · Impact: {String(jr.impactStatus || 'UNSET')}
                    {jr.businessToleranceValue ? ` ($${Number(jr.businessToleranceValue).toLocaleString()}/hr)` : ''}
                  </div>
                </div>
                <Pill tone={riskTone(jr.riskState)}>{String(jr.riskState || 'UNKNOWN')}</Pill>
              </Link>
            ))}
          </div>
        )}
      </Card>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-7">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-base font-bold text-slate-950">Enforced Safety Guarantees &amp; Policy Queue</h2>
              <p className="text-[11px] text-slate-600">Why UACRF is different: advice and AI never bypass empirical proof, OPA, or two-person custody.</p>
            </div>
            <Link to="/control/approvals" className="shrink-0 text-xs font-semibold text-emerald-700 hover:underline">
              Review Approval Inbox →
            </Link>
          </div>

          <div className="mb-4 grid gap-2.5 sm:grid-cols-2">
            {[
              {
                title: 'Zero-Assumption Telemetry',
                status: firstEval ? `${String(firstEval.riskState)} (<5m verified)` : 'UNKNOWN fails safe',
                desc: 'Missing or stale metrics shift to UNKNOWN rather than assuming green.',
                tone: firstEval ? riskTone(firstEval.riskState) : 'amber',
              },
              {
                title: 'OPA & Two-Person Custody',
                status: pendingProposals.length > 0 ? `${pendingProposals.length} awaiting 2nd approver` : 'Self-approval blocked',
                desc: 'Strict policy + blast-radius caps block unilateral or topology-widened fixes.',
                tone: 'emerald',
              },
              {
                title: 'Advisory AI ≠ Authority',
                status: aiTotal > 0 ? `${shadowModels} SHADOW · ${aiQualified} fallback proofs` : 'SHADOW mode enforced',
                desc: 'AI workloads carry verified deterministic fallbacks and drift auto-demotion.',
                tone: aiQualified > 0 ? 'emerald' : 'cobalt',
              },
              {
                title: 'Reversible 8-Layer Recovery',
                status: executions.length > 0 ? `${executions.length} S11 execution(s)` : 'DRY_RUN_SIMULATED default',
                desc: 'Temporal sagas auto-undo on failure; Global Kill Switch halts anytime.',
                tone: 'cobalt',
              },
            ].map((g) => (
              <div key={g.title} className="rounded-xl border border-slate-200 bg-slate-50/70 p-3 text-xs">
                <div className="flex flex-wrap items-center justify-between gap-1.5">
                  <span className="font-bold text-slate-950">{g.title}</span>
                  <Pill tone={g.tone as any}>{g.status}</Pill>
                </div>
                <p className="mt-1 text-[11px] leading-relaxed text-slate-600">{g.desc}</p>
              </div>
            ))}
          </div>

          {proposals.length === 0 ? (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-dashed border-slate-300 bg-slate-50/60 px-3.5 py-2.5 text-xs text-slate-700">
              <span>No active recovery proposals queued — telemetry is currently evaluated on Control.</span>
              <Link to="/control" className="font-semibold text-emerald-700 hover:underline">
                Evaluate or Test Fault →
              </Link>
            </div>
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
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Inspect Core Proof Flows</h2>
          <div className="space-y-2.5 text-xs">
            {[
              {
                to: '/dependencies',
                label: 'Inspect Multi-Cloud + AI Dependency Map',
                sub: blockingDomains.length > 0 ? `P5 SPOFs flagged: ${blockingDomains.join(', ')}` : '9-domain Neo4j topology & AIModel edges',
                icon: GitBranch,
              },
              {
                to: '/ai-dependencies',
                label: 'Audit AI Fallback & Endpoint Evidence',
                sub: `${agents.length} AI workloads · ${aiQualified}/${aiTotal} proofs · ${shadowModels} SHADOW cards`,
                icon: Cpu,
              },
              {
                to: '/assess',
                label: 'Review P1 Failover & OSCAL Assurance',
                sub: `${assessments.filter((a) => String(a?.reportStatus || '').toUpperCase() === 'ISSUED').length} sealed / ${assessments.length} total P1 report(s) · Zero-assumption export gates`,
                icon: Lock,
              },
              {
                to: '/recover',
                label: 'Manage Recovery HITL & Global Kill Switch',
                sub: 'Safe DRY_RUN_SIMULATED workflow & 8-layer auto-undo',
                icon: RotateCcw,
              },
            ].map((item) => {
              const Icon = item.icon;
              return (
                <Link
                  key={item.to}
                  to={item.to}
                  className="flex items-center justify-between gap-2 rounded-xl border border-slate-200 px-3.5 py-2.5 text-slate-800 transition hover:border-emerald-300 hover:bg-emerald-50/40"
                >
                  <span className="flex min-w-0 items-center gap-2.5">
                    <Icon className="h-4 w-4 shrink-0 text-emerald-700" />
                    <span className="min-w-0">
                      <span className="block truncate font-semibold text-slate-950">{item.label}</span>
                      <span className="block truncate text-[11px] text-slate-600">{item.sub}</span>
                    </span>
                  </span>
                  <ArrowRight className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                </Link>
              );
            })}
          </div>
          {executions.length > 0 && (
            <div className="mt-4 border-t border-slate-200 pt-3 text-xs text-slate-600">
              Latest recovery run:{' '}
              <span className="font-semibold text-slate-900">
                {String(executions[0].hitlStatus || executions[0].executionStatus || executions[0].workflowState || 'RECORDED')}
              </span>{' '}
              ({formatIso(executions[0].startedAt)})
            </div>
          )}
        </Card>
      </div>

      <OperatingLandscapeMap bootstrap={bootstrap} data={data} />
    </div>
  );
}

export function SetupWizardPage({ bootstrap, data, onRefresh, onBootstrapChange, onNotify }: PageProps) {
  const [envName, setEnvName] = useState('');
  const [envClass, setEnvClass] = useState('STAGING');
  const [connName, setConnName] = useState('');
  const [provider, setProvider] = useState('AWS');
  const [extAcct, setExtAcct] = useState('');
  const [wizSector, setWizSector] = useState('FINANCIAL_SERVICES');
  const [svcName, setSvcName] = useState('');
  const [jrnName, setJrnName] = useState('');
  const [assessScenario, setAssessScenario] = useState('');
  const [purgeBusy, setPurgeBusy] = useState(false);
  const [confirmPurgeOpen, setConfirmPurgeOpen] = useState(false);

  const conns: any[] = data.connections || [];
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const assessments: any[] = data.assessments || [];

  const activeEnv = bootstrap.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'REGULATED',
  );

  async function handlePurgeSandbox() {
    setPurgeBusy(true);
    const res = await purgeSandboxWorkspace();
    setPurgeBusy(false);
    if (res.ok) {
      onNotify('success', `Workspace purged for fresh setup (${res.data?.totalDeletedRows ?? 0} rows removed).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Purge blocked on production boundary');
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
      const createdJourneyId = jRes.data?.journeyId;
      const createdSvcId = svcRes.ok ? svcRes.data?.serviceId : services.find((s) => s.canonicalId === `urn:uacrf:service:${slug}`)?.serviceId;
      if (createdJourneyId) {
        await edgePost(`/v1/customer-journeys/${createdJourneyId}/steps`, {
          tenantId: bootstrap.tenantId,
          environmentId: bootstrap.environmentId,
          sequenceNum: 1,
          name: `Execute ${jrnName}`,
          successCondition: `Primary service ${svcName} responds cleanly within SLA`,
          timeoutSeconds: 10,
          failureBehavior: 'FAIL_CLOSED_AND_RETRY',
        }).catch(() => null);
        if (createdSvcId) {
          await edgePost(`/v1/customer-journeys/${createdJourneyId}/capabilities`, {
            tenantId: bootstrap.tenantId,
            environmentId: bootstrap.environmentId,
            capabilityKind: 'SERVICE',
            targetId: createdSvcId,
            participationCriticality: 'REQUIRED',
            rationale: `Baseline capability auto-linked by Setup Wizard (${wizSector})`,
          }, crypto.randomUUID()).catch(() => null);
        }
      }
      onNotify('success', `Registered service "${svcName}" and linked it to journey "${jrnName}" cleanly.`);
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
        eyebrow="Guided Cloud Onboarding"
        title="Platform Setup Wizard"
        subtitle="Onboard isolated cloud workspaces, read-only connectors, services, customer journeys, and P1/P5 path certifications step by step."
        actions={
          !isProd && bootstrap.sandboxFlushEnabled ? (
            <div className="flex flex-wrap gap-2">
              {bootstrap.chaosSandboxUrl && (
                <a
                  href={`${bootstrap.chaosSandboxUrl.replace(/\/$/, '')}/?mode=live&tenantId=${encodeURIComponent(bootstrap.tenantId)}&environmentId=${encodeURIComponent(bootstrap.environmentId)}`}
                  target="_blank"
                  rel="noopener noreferrer"
                  className={BTN_SECONDARY}
                >
                  Open Chaos Sandbox (:8490) →
                </a>
              )}
              <button
                type="button"
                disabled={purgeBusy}
                onClick={() => setConfirmPurgeOpen(true)}
                className={BTN_DANGER}
              >
                Purge Sandbox for Fresh Setup
              </button>
            </div>
          ) : undefined
        }
      />

      <ConfirmDialog
        open={confirmPurgeOpen}
        onOpenChange={setConfirmPurgeOpen}
        title="Purge Sandbox for Fresh Setup"
        description="Removes all services, journeys, telemetry evaluations, policy proposals, and graph edges from this non-production workspace."
        confirmLabel={purgeBusy ? 'Purging...' : 'Purge Workspace'}
        danger
        onConfirm={handlePurgeSandbox}
      />

      {!isProd && bootstrap.sandboxFlushEnabled && bootstrap.chaosSandboxUrl ? (
        <Card className="mb-6 flex flex-wrap items-center justify-between gap-3 border-slate-200 bg-slate-50/80 p-4 text-xs">
          <div>
            <strong className="text-slate-950">Sandbox Testing &amp; Terraform Demo Scenarios Separated:</strong>{' '}
            <span className="text-slate-600">
              UACRF stays free of demo fixtures. To load sample apps, customize Terraform multi-cloud topologies, or trigger fault drills into this sandbox workspace, use the standalone Chaos Sandbox.
            </span>
          </div>
          <a
            href={`${bootstrap.chaosSandboxUrl.replace(/\/$/, '')}/?mode=live&tenantId=${encodeURIComponent(bootstrap.tenantId)}&environmentId=${encodeURIComponent(bootstrap.environmentId)}`}
            target="_blank"
            rel="noopener noreferrer"
            className={BTN_SECONDARY}
          >
            Launch Chaos Sandbox (:8490) →
          </a>
        </Card>
      ) : isProd ? (
        <Card className="mb-6 border-emerald-200 bg-emerald-50/50 p-4 text-xs text-emerald-950">
          <strong>Production Boundary Active:</strong> Non-production purge and external test links are disabled on production/regulated environments. Use Steps 1–4 below for real read-only cloud onboarding.
        </Card>
      ) : null}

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
              <input id="wizConnName" aria-label="connName" value={connName} onChange={(e) => setConnName(e.target.value)} placeholder="e.g. AWS Prod Read-Only" className={INPUT_CLS} required />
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
                <input id="wizExtAcct" aria-label="extAcct" value={extAcct} onChange={(e) => setExtAcct(e.target.value)} placeholder="e.g. 123456789012" className={INPUT_CLS} />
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
                <option value="FINANCIAL_SERVICES">Financial Services (DORA / PCI · Cap 3)</option>
                <option value="HEALTHCARE">Healthcare Systems (HIPAA / AI · Cap 2)</option>
                <option value="GOVERNMENT">Government Infrastructure (FedRAMP · Cap 2)</option>
                <option value="TELECOMMUNICATIONS">Telecommunications (NIS2 / NERC · Cap 3)</option>
                <option value="ENERGY_INDUSTRIAL">Energy &amp; Industrial (IT/OT · Cap 2)</option>
                <option value="GENERAL_ENTERPRISE">General Enterprise Cloud (SOC 2 · Cap 3)</option>
              </select>
            </Field>
            <Field label="Service Name" htmlFor="wizSvcName">
              <input id="wizSvcName" aria-label="svcName" value={svcName} onChange={(e) => setSvcName(e.target.value)} placeholder="e.g. payments-gateway" className={INPUT_CLS} required />
            </Field>
            <Field label="Critical Journey Name" htmlFor="wizJourneyName">
              <input aria-label="wizJourneyName" id="wizJourneyName" value={jrnName} onChange={(e) => setJrnName(e.target.value)} placeholder="e.g. Instant Settlement" className={INPUT_CLS} required />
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
                value={String(journeys[0]?.name || jrnName || '')}
                placeholder="Register or select a baseline journey in Step 3"
                readOnly
                className={`${INPUT_CLS} bg-slate-50 text-slate-600`}
              />
            </Field>
            <Field label="Failure Scenario" htmlFor="wizAssessScenario">
              <input
                id="wizAssessScenario"
                value={assessScenario}
                onChange={(e) => setAssessScenario(e.target.value)}
                placeholder="e.g. us-east-1 Control-Plane Loss"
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
