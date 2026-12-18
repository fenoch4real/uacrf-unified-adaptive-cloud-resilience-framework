import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { applySandboxFaults, edgePost, formatEnumLabel, formatIso, riskTone } from '../lib/api';
import { PageProps } from './OverviewAndSetupPages';
import {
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

export function AdvisoryPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const findings: any[] = data.findings || [];
  const toggle = data.toggle || {};
  const [promptGoal, setPromptGoal] = useState('Validate failover independence across payment KMS keys');

  async function launchAdvisoryRun(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/orchestration-runs', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      goal: promptGoal,
      mode: 'GROUNDED_ADVISORY',
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', 'Dispatched grounded advisory analysis (read-only sandbox).');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Advisory run blocked');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S09 AI Sandbox · P7 Deterministic Arbitration"
        title="Grounded Advisory Inbox"
        subtitle="AI-generated remediation hypotheses grounded strictly against S04 evidence and S06 graph digests. Never executes infrastructure mutations directly."
        actions={<Pill tone={toggle.enabled ? 'emerald' : 'slate'}>{toggle.enabled ? 'AI Advisory Enabled' : 'Deterministic Only'}</Pill>}
      />
      <SubNavTabs
        activeTo="/advisory"
        tabs={[
          { to: '/advisory', label: 'Advisory Inbox & Triage' },
          { to: '/orchestration', label: 'Coordinated Orchestration Runs' },
        ]}
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Run Grounded Triage</h2>
          <form onSubmit={launchAdvisoryRun} className="space-y-3">
            <Field label="Triage Hypothesis Goal" htmlFor="advPromptGoal">
              <textarea id="advPromptGoal" aria-label="promptGoal" rows={3} value={promptGoal} onChange={(e) => setPromptGoal(e.target.value)} className={INPUT_CLS} />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Generate Grounded Hypotheses</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Advisory Findings ({findings.length})</h2>
          {findings.length === 0 ? (
            <EmptyState title="No Advisory Findings Yet" description="Run a grounded triage or ingest a Traversal AI-SRE webhook to review ranked hypotheses." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {findings.map((f) => (
                <div key={String(f.findingId)} className="rounded-xl border border-slate-200 p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-950">{String(f.title || f.summary)}</span>
                    <Pill tone={riskTone(f.status)}>{String(f.status || 'PROPOSED')}</Pill>
                  </div>
                  <div className="mt-1 text-slate-600">{String(f.rationale || f.recommendation || '')}</div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function KnowledgePage({ data }: PageProps) {
  const articles: any[] = data.articles || [];
  const learning: any[] = data.learningItems || [];
  return (
    <div>
      <PageHeader
        eyebrow="S08 Quantitative Knowledge & Adaptation"
        title="Knowledge Base & Post-Incident Learning"
        subtitle="Post-incident reviews, certified runbooks, and bounded self-adaptation proposals."
      />
      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Runbooks & Articles ({articles.length})</h2>
          {articles.length === 0 ? (
            <EmptyState title="No Knowledge Articles Yet" description="Certified runbooks and architecture notes appear here." />
          ) : (
            <div className="space-y-2 text-xs">
              {articles.map((a) => (
                <div key={String(a.articleId)} className="rounded-xl border border-slate-200 p-3">
                  <div className="font-bold text-slate-950">{String(a.title)}</div>
                  <div className="text-slate-600">{String(a.docCode || '')} · {String(a.docKind || 'RUNBOOK')}</div>
                </div>
              ))}
            </div>
          )}
        </Card>
        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Action Items ({learning.length})</h2>
          {learning.length === 0 ? (
            <EmptyState title="No Open Learning Items" description="All post-incident follow-ups are closed." />
          ) : (
            <div className="space-y-2 text-xs">
              {learning.map((l) => (
                <div key={String(l.learningId)} className="rounded-xl border border-slate-200 p-3">
                  <div className="font-bold text-slate-950">{String(l.summary)}</div>
                  <Pill tone={riskTone(l.status)}>{String(l.status)}</Pill>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function ModelsPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const models: any[] = data.models || [];
  const policy = data.trainingPolicy || {};

  async function toggleTraining() {
    const res = await edgePost('/v1/models/training-policy', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      trainingEnabled: !policy.trainingEnabled,
      updatedBy: bootstrap.actorName,
    });
    if (res.ok) {
      onNotify('info', !policy.trainingEnabled ? 'ML training toggle enabled.' : 'ML training disabled.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Toggle failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="ML Model Governance"
        title="Model Cards & Ray/Keras Training Guard"
        subtitle="Zero fabricated training jobs: both global server flag and tenant opt-in must be ON before training runs."
        actions={
          <button type="button" onClick={toggleTraining} className={BTN_SECONDARY}>
            Tenant Training: {policy.trainingEnabled ? 'ENABLED' : 'DISABLED'}
          </button>
        }
      />
      <Card className="p-5">
        {models.length === 0 ? (
          <EmptyState title="No ML Model Cards Registered" description="Model cards promoted into shadow evaluation appear here." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {models.map((m) => (
              <div key={String(m.modelId)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                <div>
                  <div className="font-bold text-slate-950">{String(m.modelName)} ({String(m.version)})</div>
                  <div className="text-slate-600">{String(m.purpose || '')}</div>
                </div>
                <Pill tone={riskTone(m.lifecycleStage)}>{String(m.lifecycleStage || 'SHADOW')}</Pill>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}

export function ExperimentsPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const experiments: any[] = data.experiments || [];
  const sandboxFaultsData: Record<string, any> = data.sandboxFaults || {};
  const activeEnv = bootstrap.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'REGULATED',
  );
  const [expName, setExpName] = useState('Multi-AZ DB Connection Pool Exhaustion Drill');
  const [expBlast, setExpBlast] = useState('1');
  const [faults, setFaults] = useState<Record<string, any>>(sandboxFaultsData.faults || {});
  const [faultBusy, setFaultBusy] = useState(false);
  const [faultEffect, setFaultEffect] = useState<Record<string, any> | null>(null);

  useEffect(() => {
    if (sandboxFaultsData.faults) {
      setFaults(sandboxFaultsData.faults);
    }
  }, [sandboxFaultsData.faults]);

  async function triggerFaultUpdate(payload: Record<string, any>, label: string) {
    setFaultBusy(true);
    const res = await applySandboxFaults(payload);
    setFaultBusy(false);
    if (res.ok) {
      if (res.data?.faults) setFaults(res.data.faults);
      setFaultEffect(res.data || null);
      onNotify(
        'success',
        `${label}: Control state -> ${res.data?.resultingRiskState || 'UPDATED'} (${res.data?.evaluatedServices ?? 0} services evaluated).`,
      );
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to apply sandbox fault settings');
    }
  }

  async function runExperiment(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/experiments', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      title: expName,
      blastRadiusCount: Number(expBlast),
      serviceCanonicalId: 'urn:uacrf:svc:checkout',
    });
    if (res.ok) {
      onNotify('success', `Chaos experiment "${expName}" logged.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to record chaos experiment');
    }
  }

  const faultFlags: Array<[string, string]> = [
    ['telemetry_blackout', 'Telemetry Blackout (UNKNOWN)'],
    ['rds_throttle', 'Database Throttle (SLI Breach)'],
    ['dns_degradation', 'DNS Resolution Degradation'],
    ['network_partition_loss', 'Cross-Region Network Partition'],
    ['mq_backpressure', 'Queue / Event Spine Backpressure'],
    ['graph_widened', 'Mid-Approval Graph Widening'],
    ['shared_dependency_injected', 'Inject Shared KMS SPOF'],
  ];

  return (
    <div>
      <PageHeader
        eyebrow="Chaos & Continuous Verification"
        title="Controlled Chaos Experiments"
        subtitle="Tune live sandbox faults, inject SPOF drift, or record formal chaos experiments to observe UACRF S05/S06/S07/S10 reactions."
      />

      {!isProd && bootstrap.sandboxFlushEnabled && (
        <Card className="mb-6 border-amber-200 bg-gradient-to-br from-white to-amber-50/40 p-5">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-base font-bold text-slate-950">
                Live Sandbox Application Fault Tuner
              </h2>
              <p className="text-xs text-slate-600">
                Toggle infrastructure conditions below to immediately drive S05 Zero-Assumption Control, Neo4j SPOFs, and P1–P7 approvals.
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={faultBusy}
                onClick={() => triggerFaultUpdate({ preset: 'HEALTHY' }, 'Healthy Baseline')}
                className={BTN_SECONDARY}
              >
                Reset Healthy (99.7%)
              </button>
              <button
                type="button"
                disabled={faultBusy}
                onClick={() => triggerFaultUpdate({ preset: 'DEGRADE_DB_SLI' }, 'Degraded DB SLI')}
                className={BTN_PRIMARY}
              >
                Inject DB Degradation (91.5%)
              </button>
              <button
                type="button"
                disabled={faultBusy}
                onClick={() => triggerFaultUpdate({ preset: 'STALE_TELEMETRY' }, 'Telemetry Blackout')}
                className={BTN_SECONDARY}
              >
                Trigger Telemetry Blackout (UNKNOWN)
              </button>
              <button
                type="button"
                disabled={faultBusy}
                onClick={() => triggerFaultUpdate({ preset: 'SHARED_SPOF_WIDENED' }, 'Shared KMS SPOF')}
                className={BTN_SECONDARY}
              >
                Inject Shared KMS SPOF
              </button>
            </div>
          </div>
          <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-4 text-xs">
            {faultFlags.map(([key, label]) => (
              <label key={key} className="flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 font-medium text-slate-800">
                <input
                  type="checkbox"
                  checked={Boolean(faults[key])}
                  onChange={(e) => setFaults((prev) => ({ ...prev, [key]: e.target.checked }))}
                />
                <span>{label}</span>
              </label>
            ))}
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={faultBusy}
                onClick={() => triggerFaultUpdate({ updates: faults }, 'Custom Fault Matrix')}
                className={`${BTN_PRIMARY} w-full`}
              >
                Apply Toggles to UACRF
              </button>
            </div>
          </div>
          {faultEffect && (
            <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-xs">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold text-slate-950">Live UACRF Effect:</span>
                <Pill tone={riskTone(faultEffect.resultingRiskState)}>
                  {String(faultEffect.resultingRiskState || 'UPDATED')}
                </Pill>
                {faultEffect.certificationStatus && (
                  <Pill tone={faultEffect.certificationStatus === 'CERTIFIED' ? 'emerald' : 'rose'}>
                    P5: {String(faultEffect.certificationStatus)}
                  </Pill>
                )}
              </div>
              <div className="flex gap-3">
                <Link to="/control" className="font-semibold text-emerald-700 hover:underline">Control Heatmap →</Link>
                <Link to="/control/approvals" className="font-semibold text-emerald-700 hover:underline">Approvals →</Link>
                <Link to="/dependencies" className="font-semibold text-emerald-700 hover:underline">Dependency Graph →</Link>
              </div>
            </div>
          )}
        </Card>
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Log Chaos Experiment</h2>
          <form onSubmit={runExperiment} className="space-y-3 text-xs">
            <Field label="Experiment Title" htmlFor="expName">
              <input id="expName" aria-label="Experiment Title" value={expName} onChange={(e) => setExpName(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <Field label="Max Blast Radius (Services)" htmlFor="expBlast">
              <input id="expBlast" aria-label="Blast Radius Count" type="number" min={1} max={10} value={expBlast} onChange={(e) => setExpBlast(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Record Chaos Experiment</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          {experiments.length === 0 ? (
            <EmptyState title="No Experiments Logged Yet" description="Run chaos drills in this environment or launch UACRF Chaos Workbench on port 8490." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {experiments.map((ex) => (
                <div key={String(ex.experimentId)} className="rounded-xl border border-slate-200 p-3">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-950">{String(ex.title)}</span>
                    <Pill tone={riskTone(ex.outcome)}>{String(ex.outcome || 'RECORDED')}</Pill>
                  </div>
                  <div className="text-slate-500">{formatIso(ex.executedAt)}</div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function OrchestrationPage({ data }: PageProps) {
  const runs: any[] = data.runs || [];
  return (
    <div>
      <PageHeader eyebrow="Multi-Agent Coordinator" title="Coordinated Orchestration Runs" subtitle="Audit ledger of multi-agent grounding runs." />
      <SubNavTabs
        activeTo="/orchestration"
        tabs={[
          { to: '/advisory', label: 'Advisory Inbox & Triage' },
          { to: '/orchestration', label: 'Coordinated Orchestration Runs' },
        ]}
      />
      <Card className="p-5">
        {runs.length === 0 ? (
          <EmptyState title="No Orchestration Runs" description="Launch an advisory run in Advisory Inbox to inspect multi-step grounding traces." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {runs.map((r, i) => (
              <div key={String(r.runId || i)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3.5">
                <div>
                  <div className="font-bold text-slate-950">{String(r.goal || r.caseTitle || r.runId)}</div>
                  <div className="font-mono-code mt-0.5 text-slate-500">
                    Mode: {formatEnumLabel(r.mode || 'GROUNDED_ADVISORY')} · {formatIso(r.createdAt || r.startedAt)}
                  </div>
                </div>
                <Pill tone={riskTone(r.status || 'COMPLETED')}>{formatEnumLabel(r.status || 'COMPLETED')}</Pill>
              </div>
            ))}
            <RawJsonToggle label="View Orchestration Ledger JSON" data={runs} />
          </div>
        )}
      </Card>
    </div>
  );
}

export function ComputePage({ data }: PageProps) {
  const placements: any[] = data.placements || [];
  return (
    <div>
      <PageHeader eyebrow="Multi-Cloud Infrastructure Mapping" title="Compute Placements & Provider Aliases" subtitle="Track EKS, GKE, AKS, OKE, and serverless placement distribution." />
      <SubNavTabs
        activeTo="/compute"
        tabs={[
          { to: '/services', label: 'Registered Services & Inbox' },
          { to: '/compute', label: 'Compute Placements & Aliases' },
        ]}
      />
      <Card className="p-5">
        {placements.length === 0 ? (
          <EmptyState title="No Compute Placements Mapped" description="Poll cloud inventory in Connections to normalize Kubernetes and VM placements." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {placements.map((p, i) => (
              <div key={String(p.placementId || i)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3.5">
                <div>
                  <div className="font-bold text-slate-950">{String(p.clusterName || p.runtimeName || p.providerResourceId)}</div>
                  <div className="font-mono-code mt-0.5 text-slate-500">
                    {String(p.provider || 'CLOUD')} · {String(p.region || '--')} · {String(p.platformKind || 'KUBERNETES')}
                  </div>
                </div>
                <Pill tone="cobalt">{String(p.region || 'MULTI_AZ')}</Pill>
              </div>
            ))}
            <RawJsonToggle label="View Placement Metadata JSON" data={placements} />
          </div>
        )}
      </Card>
    </div>
  );
}
