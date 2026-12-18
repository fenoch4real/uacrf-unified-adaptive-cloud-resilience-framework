import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  AlertTriangle,
  Download,
  Lock,
  Play,
  ShieldAlert,
  ShieldCheck,
  Unlock,
} from 'lucide-react';
import { edgePost, formatIso, riskTone } from '../lib/api';
import { PageProps } from './OverviewAndSetupPages';
import {
  BTN_DANGER,
  BTN_EMERALD,
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  EmptyState,
  INPUT_CLS,
  KpiTile,
  PageHeader,
  Pill,
  SlideOverDrawer,
} from '../components/UiPrimitives';

export function ControlPage({ bootstrap, data, onRefresh, onNotify }: PageProps & { approvalsMode?: boolean }) {
  const fleetRows: any[] = data.fleetRows || [];
  const fleetSummary = data.fleetSummary || { total: 0, normal: 0, degraded: 0, unknown: 0, journeys: 0 };
  const proposals: any[] = data.proposals || [];
  const evaluations: any[] = data.evaluations || [];
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const evaluation: Record<string, any> = data.evaluation || {};

  const [evalService, setEvalService] = useState(
    String(evaluation.serviceCanonicalId || services[0]?.canonicalId || 'urn:uacrf:svc:checkout'),
  );
  const [sliValue, setSliValue] = useState('98.4');
  const [telemetryAge, setTelemetryAge] = useState('20');
  const [sseLive, setSseLive] = useState(true);
  const [inspectProposal, setInspectProposal] = useState<any | null>(null);

  async function runEvaluate(e: React.FormEvent) {
    e.preventDefault();
    const svcObj = services.find((s) => String(s.canonicalId) === evalService);
    const shortName = String(svcObj?.name || evalService.split(':').slice(-1)[0] || 'Service');
    const ageNum = Number(telemetryAge);
    const res = await edgePost('/v1/control/evaluate', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: evalService,
      serviceName: shortName,
      journeyName: String(evaluation.journeyName || journeys[0]?.name || 'Core Resilience Journey'),
      ownerName: bootstrap.actorName,
      orderSuccessRatePct: Number(sliValue),
      telemetryStale: ageNum > 300,
    });
    if (res.ok) {
      onNotify('success', `Evaluated ${evalService}: state = ${res.data?.riskState || 'RECORDED'}`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Evaluation failed');
    }
  }

  async function decideProposal(proposalId: string, decision: 'APPROVE' | 'REJECT') {
    const res = await edgePost(`/v1/policy/proposals/${proposalId}/approve`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      approverName: bootstrap.actorName,
      decision,
    });
    if (res.ok) {
      onNotify('success', `Proposal ${decision === 'APPROVE' ? 'approved' : 'rejected'} independently.`);
      setInspectProposal(null);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Policy decision blocked (check two-person rule)');
    }
  }

  async function mintAuthorization(proposalId: string) {
    const res = await edgePost(`/v1/policy/proposals/${proposalId}/authorizations`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      currentGraphRevision: 'rev-1',
      currentSubgraphDigest: 'sha256:baseline-subgraph',
      currentBlastRadiusCount: 2,
      fallbackChanged: false,
      audience: 'uacrf-recovery',
    });
    if (res.ok) {
      onNotify('success', `Bounded recovery authorization issued (${res.data?.deltaClassification || 'VERIFIED'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Authorization blocked by OPA / topology widening guard (409)');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S05 Zero-Assumption Control · S10 Policy Gate"
        title={data.approvalsMode ? 'Two-Person Approval Inbox (P1–P7)' : 'Live Control & Fleet Health'}
        subtitle="Strict Zero-Assumption evaluation: missing or stale telemetry maps cleanly to UNKNOWN · NOT EVALUATED. Proposals pass independent two-person review and OPA topology-delta verification."
        actions={
          <>
            <button
              id="sseToggleBtn"
              type="button"
              onClick={() => setSseLive((v) => !v)}
              className={BTN_SECONDARY}
            >
              {sseLive ? 'Live Stream: ON' : 'Live Stream: PAUSED'}
            </button>
            <a href="/control/export" className={BTN_SECONDARY}>
              <Download className="h-3.5 w-3.5" /> Export Control Snapshot
            </a>
            <Link to="/recover" className={BTN_PRIMARY}>
              Recovery Queue →
            </Link>
          </>
        }
      />

      <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <KpiTile
          label="Fleet Normal"
          value={fleetSummary.normal}
          note={`${fleetSummary.total} total registered services`}
          tone="emerald"
          icon={<ShieldCheck className="h-4 w-4" />}
        />
        <KpiTile
          label="Degraded / At Risk"
          value={fleetSummary.degraded}
          note="Requiring bounded recovery review"
          tone={fleetSummary.degraded > 0 ? 'rose' : 'slate'}
          icon={<AlertTriangle className="h-4 w-4" />}
        />
        <KpiTile
          label="UNKNOWN (Zero-Assumption)"
          value={fleetSummary.unknown}
          note="Missing or stale SLI held from action"
          tone="amber"
          icon={<Activity className="h-4 w-4" />}
        />
        <KpiTile
          label="Active Evaluation"
          value={evaluations.length === 0 ? 'UNKNOWN · NOT EVALUATED' : String(evaluation.riskState || 'UNKNOWN')}
          note={evaluations.length === 0 ? 'No Control Evaluation in This Environment Yet' : String(evaluation.serviceCanonicalId || '')}
          tone={riskTone(evaluation.riskState)}
        />
      </div>

      {/* Fleet Heatmap */}
      <Card className="mb-6 p-5">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="font-display text-base font-bold text-slate-950">
              Multi-Service Fleet & Journey Portfolio Heatmap
            </h2>
            <p className="text-xs text-slate-600">
              Click any service row to target evaluation or inspect dependent recovery proposals.
            </p>
          </div>
          <Pill tone="slate">{fleetSummary.journeys} Customer Journeys</Pill>
        </div>

        {fleetRows.length === 0 ? (
          <EmptyState
            title="No Control Evaluation in This Environment Yet"
            description="UNKNOWN · NOT EVALUATED — connect telemetry or register services before evaluating SLO breach risk."
            action={
              <Link to="/setup" className={BTN_PRIMARY}>
                Open Setup Wizard
              </Link>
            }
          />
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {fleetRows.map((row) => (
              <button
                key={String(row.canonicalId)}
                type="button"
                onClick={() => setEvalService(String(row.canonicalId))}
                className="flex flex-col justify-between rounded-xl border border-slate-200 bg-slate-50/70 p-3.5 text-left transition hover:border-emerald-400 hover:bg-white"
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="text-sm font-bold text-slate-950">{String(row.name)}</div>
                    <div className="font-mono-code text-[11px] text-slate-500">{String(row.canonicalId)}</div>
                  </div>
                  <Pill tone={riskTone(row.riskState)}>{String(row.riskState)}</Pill>
                </div>
                <div className="mt-3 flex items-center justify-between border-t border-slate-200/80 pt-2 text-[11px] text-slate-600">
                  <span>SLI: <strong className="text-slate-950">{String(row.observedSliValue)}</strong></span>
                  <span>{String(row.journeyName)}</span>
                </div>
              </button>
            ))}
          </div>
        )}
      </Card>

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Zero-Assumption Evaluator Form */}
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-2 text-base font-bold text-slate-950">
            Zero-Assumption SLI Evaluator
          </h2>
          <p className="mb-4 text-xs text-slate-600">
            Submits live telemetry sample to S05 rule evaluator (stale age &gt; 300s automatically holds as UNKNOWN).
          </p>
          <form onSubmit={runEvaluate} className="space-y-3">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Service Canonical ID</label>
              <input aria-label="evalService" value={evalService} onChange={(e) => setEvalService(e.target.value)} className={INPUT_CLS} required />
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">SLI Success %</label>
                <input aria-label="sliValue" value={sliValue} onChange={(e) => setSliValue(e.target.value)} className={INPUT_CLS} />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">Age (s)</label>
                <input aria-label="telemetryAge" value={telemetryAge} onChange={(e) => setTelemetryAge(e.target.value)} className={INPUT_CLS} />
              </div>
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              Evaluate Control State
            </button>
          </form>
        </Card>

        {/* Policy Proposals & Two-Person Approvals */}
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Policy Proposals & Single-Use JWS Authorizations
          </h2>
          {proposals.length === 0 ? (
            <EmptyState
              title="No Pending Recovery Proposals"
              description="Evaluate a breaching SLI or load a verified incident to generate an OPA-checked proposal."
            />
          ) : (
            <div className="space-y-3">
              {proposals.map((p) => (
                <div
                  key={String(p.proposalId)}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 p-3.5"
                >
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-bold text-slate-950">{String(p.summaryTitle || p.actionType)}</span>
                      <Pill tone={riskTone(p.policyOutcome)}>{String(p.policyOutcome)}</Pill>
                      <Pill tone={riskTone(p.approvalStatus)}>{String(p.approvalStatus)}</Pill>
                    </div>
                    <div className="font-mono-code mt-1 text-[11px] text-slate-500">
                      {String(p.serviceCanonicalId)} · Proposer: {String(p.proposerName || 'Operator')} · Blast: {String(p.blastRadiusCount)}
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      onClick={() => decideProposal(String(p.proposalId), 'APPROVE')}
                      className={BTN_EMERALD}
                    >
                      Approve
                    </button>
                    <button
                      type="button"
                      onClick={() => decideProposal(String(p.proposalId), 'REJECT')}
                      className={BTN_DANGER}
                    >
                      Reject
                    </button>
                    <button
                      type="button"
                      onClick={() => mintAuthorization(String(p.proposalId))}
                      className={BTN_SECONDARY}
                    >
                      Mint JWS Auth
                    </button>
                    <button
                      type="button"
                      onClick={() => setInspectProposal(p)}
                      className={BTN_SECONDARY}
                    >
                      Inspect
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <SlideOverDrawer
        open={Boolean(inspectProposal)}
        onOpenChange={(v) => !v && setInspectProposal(null)}
        title={String(inspectProposal?.summaryTitle || 'Proposal Details')}
        description="P1–P7 Governance Audit Payload & Topology Digest Binding"
      >
        {inspectProposal && (
          <div className="space-y-4 text-xs">
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3">
              <div><strong>Proposal ID:</strong> <span className="font-mono-code">{String(inspectProposal.proposalId)}</span></div>
              <div className="mt-1"><strong>Subgraph Digest:</strong> <span className="font-mono-code">{String(inspectProposal.subgraphDigest)}</span></div>
              <div className="mt-1"><strong>Evaluation Engine:</strong> {String(inspectProposal.evaluationEngine || 'OPA')}</div>
            </div>
            <pre tabIndex={0} className="font-mono-code overflow-x-auto rounded-xl bg-slate-950 p-4 text-[11px] text-emerald-300">
              {JSON.stringify(inspectProposal, null, 2)}
            </pre>
          </div>
        )}
      </SlideOverDrawer>
    </div>
  );
}

export function RecoverPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const executions: any[] = data.executions || [];
  const authorizations: any[] = data.authorizations || [];
  const killSwitch = data.killSwitch || {};
  const liveMode = data.liveMode || {};
  const killActive = Boolean(killSwitch.active);
  const liveEnabled = Boolean(liveMode.liveExecutionEnabled);

  async function toggleKillSwitch() {
    const res = await edgePost('/v1/recovery/kill-switch', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      active: !killActive,
      reason: !killActive ? 'Operator emergency brake engaged' : 'Operator cleared kill switch',
      actorName: bootstrap.actorName,
    });
    if (res.ok) {
      onNotify('info', !killActive ? 'GLOBAL KILL SWITCH ENGAGED — live recovery halted.' : 'Kill switch cleared.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to toggle kill switch');
    }
  }

  async function toggleLiveMode() {
    const res = await edgePost('/v1/recovery/live-mode', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      liveExecutionEnabled: !liveEnabled,
      actorName: bootstrap.actorName,
      reason: 'Operator execution mode toggle',
    });
    if (res.ok) {
      onNotify('info', !liveEnabled ? 'Live cloud adapter execution ENABLED.' : 'Reverted to DRY_RUN_SIMULATED mode.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to toggle live mode');
    }
  }

  async function executeAuth(authId: string) {
    const res = await edgePost('/v1/recovery/executions', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      authorizationId: authId,
      initiatedBy: bootstrap.actorName,
    });
    if (res.ok) {
      onNotify('success', `Triggered S11 recovery workflow: ${res.data?.executionStatus || 'STARTED'}`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Recovery execution blocked');
    }
  }

  async function confirmHitl(executionId: string, decision: 'CONFIRM' | 'ABORT') {
    const res = await edgePost(`/v1/recovery/executions/${executionId}/confirm`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      decision,
      confirmedBy: bootstrap.actorName,
    });
    if (res.ok) {
      onNotify('success', `HITL ${decision} processed cleanly.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'HITL signal failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S11 Write-Isolated Executor · Temporal Durable State"
        title="Recovery & Kill Switch Console"
        subtitle="Executions default strictly to DRY_RUN_SIMULATED until explicitly armed. Human-in-the-loop (HITL) confirm/abort signals and P6 automatic rollback protect production workloads."
        actions={
          <>
            <button type="button" onClick={toggleLiveMode} className={BTN_SECONDARY}>
              {liveEnabled ? <Unlock className="h-3.5 w-3.5 text-blue-600" /> : <Lock className="h-3.5 w-3.5" />}
              {liveEnabled ? 'Mode: LIVE_ENABLED' : 'Mode: DRY_RUN_SIMULATED'}
            </button>
            <button
              type="button"
              onClick={toggleKillSwitch}
              className={killActive ? BTN_EMERALD : BTN_DANGER}
            >
              <ShieldAlert className="h-3.5 w-3.5" />
              {killActive ? 'Clear Kill Switch' : 'Engage Global Kill Switch'}
            </button>
          </>
        }
      />

      {killActive && (
        <div className="mb-6 rounded-xl border-2 border-rose-300 bg-rose-50 p-4 text-sm font-semibold text-rose-950">
          GLOBAL KILL SWITCH ACTIVE — All mutating recovery executions are halted immediately.
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Authorized Bounded Envelopes ({authorizations.length})
          </h2>
          {authorizations.length === 0 ? (
            <EmptyState
              title="No Active Single-Use Authorizations"
              description="Approve a recovery proposal and mint its bounded authorization token in Control first."
              action={
                <Link to="/control/approvals" className={BTN_PRIMARY}>
                  Open Approval Inbox
                </Link>
              }
            />
          ) : (
            <div className="space-y-2.5">
              {authorizations.map((a) => (
                <div key={String(a.authorizationId)} className="rounded-xl border border-slate-200 p-3 text-xs">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono-code font-semibold text-slate-900">{String(a.serviceCanonicalId)}</span>
                    <Pill tone={riskTone(a.status)}>{String(a.status || 'ISSUED')}</Pill>
                  </div>
                  <div className="mt-1 text-slate-600">Action: {String(a.actionType)} · Expires: {formatIso(a.expiresAt)}</div>
                  <button
                    type="button"
                    onClick={() => executeAuth(String(a.authorizationId))}
                    className={`${BTN_PRIMARY} mt-2.5 w-full`}
                  >
                    <Play className="h-3.5 w-3.5" /> Dispatch Durable Recovery Workflow
                  </button>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card className="p-5 lg:col-span-7">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">
            Recovery Executions & HITL Signals ({executions.length})
          </h2>
          {executions.length === 0 ? (
            <EmptyState
              title="No Recovery Workflows Dispatched Yet"
              description="Authorized workflows execute safely behind synthetic probe verification and reversible compensation hooks."
            />
          ) : (
            <div className="space-y-3">
              {executions.map((ex) => (
                <div key={String(ex.executionId)} className="rounded-xl border border-slate-200 p-3.5 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold text-slate-950">{String(ex.serviceCanonicalId || ex.executionId)}</span>
                    <div className="flex items-center gap-2">
                      <Pill tone={riskTone(ex.executionMode)}>{String(ex.executionMode || 'DRY_RUN_SIMULATED')}</Pill>
                      <Pill tone={riskTone(ex.executionStatus)}>{String(ex.executionStatus)}</Pill>
                    </div>
                  </div>
                  <div className="mt-1 text-slate-600">
                    Step: {String(ex.currentStep || 'VALIDATING')} · Started {formatIso(ex.startedAt)}
                  </div>
                  {String(ex.executionStatus) === 'AWAITING_HITL' && (
                    <div className="mt-3 flex gap-2">
                      <button
                        type="button"
                        onClick={() => confirmHitl(String(ex.executionId), 'CONFIRM')}
                        className={BTN_EMERALD}
                      >
                        Confirm HITL Execution
                      </button>
                      <button
                        type="button"
                        onClick={() => confirmHitl(String(ex.executionId), 'ABORT')}
                        className={BTN_DANGER}
                      >
                        Abort & Compensate
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
