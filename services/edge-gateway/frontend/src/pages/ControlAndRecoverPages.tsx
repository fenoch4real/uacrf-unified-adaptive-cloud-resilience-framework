import React, { useEffect, useRef, useState } from 'react';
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
import { edgePost, formatEnumLabel, formatIso, riskTone, shortUrn } from '../lib/api';
import { PageProps } from './OverviewAndSetupPages';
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
  RawJsonToggle,
  SlideOverDrawer,
} from '../components/UiPrimitives';

const ACTION_TO_ADAPTER: Record<string, string> = {
  K8S_ROLLBACK_DEPLOYMENT: 'k8s-rollback-adapter',
  AWS_ASG_SCALE: 'multi-cloud-compute-adapter',
  AWS_ECS_ROLLBACK: 'multi-cloud-compute-adapter',
  GCP_MIG_ROLLBACK: 'multi-cloud-compute-adapter',
  CLOUD_RUN_TRAFFIC_SPLIT: 'multi-cloud-compute-adapter',
  AZURE_VMSS_REIMAGE: 'multi-cloud-compute-adapter',
  TRAFFIC_SHIFT_ROLLBACK: 'multi-cloud-traffic-adapter',
  CLOUD_CAPACITY_SCALE: 'multi-cloud-traffic-adapter',
  OCI_BACKEND_DRAIN: 'multi-cloud-traffic-adapter',
  AZURE_TRAFFIC_DRAIN: 'multi-cloud-traffic-adapter',
};

function resolveAdapterKey(actionType: unknown): string {
  const key = String(actionType || '').trim().toUpperCase();
  return ACTION_TO_ADAPTER[key] || 'multi-cloud-traffic-adapter';
}

export function ControlPage({ bootstrap, data, onRefresh, onNotify }: PageProps & { approvalsMode?: boolean }) {
  const fleetRows: any[] = data.fleetRows || [];
  const journeyHealthRows: any[] = data.journeyHealthRows || [];
  const fleetSummary = data.fleetSummary || { total: 0, normal: 0, degraded: 0, unknown: 0, journeys: 0 };
  const proposals: any[] = data.proposals || [];
  const authorizations: any[] = data.authorizations || [];
  const evaluations: any[] = data.evaluations || [];
  const breakGlassGrants: any[] = data.breakGlassGrants || [];
  const importConflicts: any[] = data.importConflicts || [];
  const authProposalIds = new Set(authorizations.map((a) => String(a.proposalId || '')).filter(Boolean));
  const services: any[] = data.services || [];
  const journeys: any[] = data.journeys || [];
  const evaluation: Record<string, any> = data.evaluation || {};
  const graphRevisionObj: Record<string, any> = data.graphRevision || {};
  const sectorProfile: Record<string, any> = data.sectorProfile || {};

  const [evalService, setEvalService] = useState(
    String(evaluation.serviceCanonicalId || services[0]?.canonicalId || ''),
  );
  const serviceEditedRef = useRef(false);
  const focusedEval =
    evaluations.find((ev) => String(ev.serviceCanonicalId) === evalService) ||
    fleetRows.find((r) => String(r.canonicalId) === evalService) ||
    evaluation;
  const [sliValue, setSliValue] = useState('');
  const [telemetryAge, setTelemetryAge] = useState('');
  const [propActionType, setPropActionType] = useState('TRAFFIC_SHIFT_ROLLBACK');
  const [simulateWidening, setSimulateWidening] = useState(false);
  const [propSummary, setPropSummary] = useState('');
  const [propTargetVersion, setPropTargetVersion] = useState('');
  const [propBlastRadius, setPropBlastRadius] = useState('1');
  const [propReversible, setPropReversible] = useState(true);
  const [sseLive, setSseLive] = useState(true);
  const [domainFilter, setDomainFilter] = useState('ALL');
  const [inspectProposal, setInspectProposal] = useState<any | null>(null);
  const [rejectTarget, setRejectTarget] = useState<any | null>(null);
  const [rejectReason, setRejectReason] = useState('');
  const [bgJustif, setBgJustif] = useState('');
  const [bgTtl, setBgTtl] = useState('15');
  const [bgMfa, setBgMfa] = useState(false);
  const [impSliName, setImpSliName] = useState('availability_pct');
  const [impLocalTarget, setImpLocalTarget] = useState('99.9');
  const [impIncomingTarget, setImpIncomingTarget] = useState('99.5');
  const lastSnapSigRef = useRef<string>('');

  useEffect(() => {
    if (serviceEditedRef.current) return;
    const preferred = evaluation.serviceCanonicalId || services[0]?.canonicalId;
    if (preferred && String(preferred) !== evalService) {
      setEvalService(String(preferred));
    }
  }, [evaluation.serviceCanonicalId, services]);

  useEffect(() => {
    if (!sseLive || typeof EventSource === 'undefined') return;
    const es = new EventSource('/events/stream');
    es.addEventListener('snapshot', (evt: MessageEvent) => {
      try {
        const snap = JSON.parse(evt.data);
        const sig = `${snap.riskState}|${snap.observedSliValue}|${snap.proposalsCount}`;
        if (lastSnapSigRef.current && lastSnapSigRef.current !== sig) {
          onRefresh();
        }
        lastSnapSigRef.current = sig;
      } catch {
        // Ignore malformed SSE heartbeats
      }
    });
    return () => es.close();
  }, [sseLive, bootstrap.environmentId]);

  const uniqueDomains = ['ALL', ...Array.from(new Set(fleetRows.map((r) => String(r.domain || 'Core'))))];
  const visibleFleet = domainFilter === 'ALL' ? fleetRows : fleetRows.filter((r) => String(r.domain || 'Core') === domainFilter);

  async function runEvaluate(e: React.FormEvent) {
    e.preventDefault();
    const svcObj = services.find((s) => String(s.canonicalId) === evalService);
    const fleetObj = fleetRows.find((r) => String(r.canonicalId) === evalService);
    const shortName = String(svcObj?.name || evalService.split(':').slice(-1)[0] || 'Service');
    const resolvedJourneyName = String(
      (fleetObj?.linkedJourneys && fleetObj.linkedJourneys[0]) ||
        (fleetObj?.journeyName && fleetObj.journeyName !== 'Unmapped' ? fleetObj.journeyName : '') ||
        evaluation.journeyName ||
        journeys[0]?.name ||
        'Core Resilience Journey',
    );
    const ageNum = telemetryAge.trim() ? Number(telemetryAge) : 0;
    const res = await edgePost('/v1/control/evaluate', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: evalService,
      serviceName: shortName,
      journeyName: resolvedJourneyName,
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

  async function submitProposal(e: React.FormEvent) {
    e.preventDefault();
    const matchedEval = evaluations.find((ev) => String(ev.serviceCanonicalId) === evalService) || evaluation;
    const qual = matchedEval?.riskState && String(matchedEval.riskState) !== 'UNKNOWN' ? 'VERIFIED' : 'UNKNOWN';
    const currentRev = String(graphRevisionObj.revisionId || 'rev-1');
    const currentDigest = String(graphRevisionObj.subgraphDigest || 'sha256:baseline-subgraph');
    const res = await edgePost('/v1/policy/proposals', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: evalService,
      actionType: propActionType,
      summaryTitle: propSummary || `Bounded ${formatEnumLabel(propActionType)} for ${shortUrn(evalService)}`,
      targetVersion: propTargetVersion || 'standby-verified',
      reversible: propReversible,
      blastRadiusCount: Math.max(1, Number(propBlastRadius) || 1),
      environmentKind: bootstrap.activeEnvironment?.production ? 'production' : 'nonproduction',
      proposerName: bootstrap.actorName || 'Platform Operator',
      graphRevision: currentRev,
      subgraphDigest: currentDigest,
      evidenceQualification: qual,
      rationale: `Submitted from Control console (${matchedEval?.riskState || 'OPERATOR_INITIATED'})`,
      graphReconciliationStatus: 'COMPLETE',
      runbookCertified: true,
      sectorMaxBlastRadius: Number(sectorProfile.maxAutonomyLevel != null ? Math.max(1, sectorProfile.maxAutonomyLevel) : 3),
      requireDistinctApproval: sectorProfile.requiresDualApproval !== false,
    });
    if (res.ok) {
      setPropSummary('');
      onNotify('success', `Recovery proposal queued (${res.data?.policyOutcome || 'PENDING_APPROVAL'}) for two-person custody.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Policy gate blocked proposal (check OPA / zero-assumption checks)');
    }
  }

  async function decideProposal(proposalId: string, decision: 'APPROVE' | 'REJECT', rationale?: string) {
    const res = await edgePost(`/v1/policy/proposals/${proposalId}/approve`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      approverName: bootstrap.actorName,
      decision,
      rationale: rationale || undefined,
    });
    if (res.ok) {
      onNotify('success', `Proposal ${decision === 'APPROVE' ? 'approved' : 'rejected'} independently.`);
      setInspectProposal(null);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Policy decision blocked (check two-person rule)');
    }
  }

  async function submitBreakGlass(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/policy/break-glass', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: evalService || 'urn:uacrf:service:payments-gateway',
      actionType: propActionType,
      requestedBy: bootstrap.actorName || 'Operator',
      justification: bgJustif.trim() || 'Emergency incident escalation override',
      mfaStepUpVerified: bgMfa,
      ttlMinutes: Math.max(1, Number(bgTtl) || 15),
    });
    if (res.ok) {
      setBgJustif('');
      onNotify('success', `Break-glass JWS issued (post-incident review: ${res.data?.postIncidentReviewStatus || 'PENDING'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Break-glass blocked (requires step-up MFA and TTL <= 120m)');
    }
  }

  async function previewObjectiveImport(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/objectives/import-preview', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: evalService || 'urn:uacrf:service:payments-gateway',
      sliName: impSliName.trim() || 'availability_pct',
      localSloTarget: Number(impLocalTarget) || 99.9,
      incomingSloTarget: Number(impIncomingTarget) || 99.5,
    });
    if (res.ok) {
      onNotify('info', `Objective import previewed (${res.data?.resolutionStrategy || 'PENDING'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to preview objective import');
    }
  }

  async function resolveImportConflict(conflictId: string, strategy: string) {
    const res = await edgePost(`/v1/objectives/import-resolve/${conflictId}`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      strategy,
      resolvedBy: bootstrap.actorName || 'Operator',
    });
    if (res.ok) {
      onNotify('success', `Resolved objective conflict via ${strategy}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to resolve conflict');
    }
  }

  async function mintAuthorization(proposal: Record<string, any>) {
    const proposalId = String(proposal.proposalId || '');
    const adapterKey = resolveAdapterKey(proposal.actionType);
    const baseBlast = Number(proposal.blastRadiusCount || 1);
    const res = await edgePost(`/v1/policy/proposals/${proposalId}/authorizations`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      currentGraphRevision: simulateWidening ? `${String(proposal.graphRevision || 'rev-1')}-widened` : String(proposal.graphRevision || 'rev-1'),
      currentSubgraphDigest: simulateWidening ? 'sha256:widened-blast-radius' : String(proposal.subgraphDigest || 'sha256:baseline-subgraph'),
      currentBlastRadiusCount: simulateWidening ? baseBlast + 3 : baseBlast,
      fallbackChanged: simulateWidening,
      audience: adapterKey,
    });
    if (res.ok) {
      onNotify('success', `Bounded recovery authorization issued for ${adapterKey} (${res.data?.deltaClassification || 'VERIFIED'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Authorization blocked by OPA / topology widening guard (409)');
    }
  }

  const proposalsBlock = (
    <Card className="min-w-0 p-5 lg:col-span-8">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-base font-bold text-slate-950">
          Policy Proposals &amp; Single-Use JWS Authorizations ({proposals.length})
        </h2>
        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] font-medium text-slate-700">
            <input
              type="checkbox"
              checked={simulateWidening}
              onChange={(e) => setSimulateWidening(e.target.checked)}
              className="h-3.5 w-3.5 rounded accent-amber-600"
            />
            Simulate P2 Widening (409)
          </label>
          <Link to="/recover" className="text-xs font-semibold text-emerald-700 hover:underline">
            View Recovery Queue →
          </Link>
        </div>
      </div>
      {proposals.length === 0 ? (
        <EmptyState
          title="No Pending Recovery Proposals"
          description="Submit a bounded recovery proposal using the form beside this queue (or evaluate a breaching SLI first so evidence qualifies as VERIFIED)."
          action={
            data.approvalsMode ? (
              <Link to="/control" className={BTN_PRIMARY}>
                Open Control &amp; Proposal Form →
              </Link>
            ) : undefined
          }
        />
      ) : (
        <div className="space-y-3">
          {proposals.map((p) => {
            const approvalState = String(p.approvalStatus || '').toUpperCase();
            const isDecided = approvalState === 'APPROVED' || approvalState === 'REJECTED';
            const isRejected = approvalState === 'REJECTED';
            const alreadyMinted = authProposalIds.has(String(p.proposalId || ''));
            return (
            <div
              key={String(p.proposalId)}
              className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 p-3.5"
            >
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-sm font-bold text-slate-950">
                    {String(p.summaryTitle || formatEnumLabel(p.actionType))}
                  </span>
                  <Pill tone={riskTone(p.policyOutcome)}>{formatEnumLabel(p.policyOutcome)}</Pill>
                  <Pill tone={riskTone(p.approvalStatus)}>{formatEnumLabel(p.approvalStatus)}</Pill>
                  {alreadyMinted && <Pill tone="cobalt">JWS Minted</Pill>}
                </div>
                <div className="font-mono-code mt-1 truncate text-[11px] text-slate-500" title={String(p.serviceCanonicalId)}>
                  {shortUrn(p.serviceCanonicalId)} · Route: {String(p.targetVersion || 'standby-verified')} · Proposer: {String(p.proposerName || 'Operator')} · Blast: {String(p.blastRadiusCount)}
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {!isDecided && (
                  <>
                    <button
                      type="button"
                      onClick={() => decideProposal(String(p.proposalId), 'APPROVE')}
                      className={BTN_EMERALD}
                    >
                      Approve
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setRejectTarget(p);
                        setRejectReason('');
                      }}
                      className={BTN_DANGER}
                    >
                      Reject
                    </button>
                  </>
                )}
                {!isRejected && (
                  <button
                    type="button"
                    disabled={alreadyMinted}
                    onClick={() => mintAuthorization(p)}
                    className={BTN_SECONDARY}
                  >
                    {alreadyMinted ? 'JWS Minted' : 'Mint JWS Auth'}
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setInspectProposal(p)}
                  className={BTN_SECONDARY}
                >
                  Inspect
                </button>
              </div>
            </div>
            );
          })}
        </div>
      )}
    </Card>
  );

  const evaluatorBlock = (
    <Card className="min-w-0 p-5 lg:col-span-4">
      <h2 className="font-display mb-2 text-base font-bold text-slate-950">
        Zero-Assumption SLI Evaluator
      </h2>
      {focusedEval && focusedEval.serviceCanonicalId && (
        <div className="mb-3 rounded-xl border border-slate-200 bg-slate-50/80 p-3 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-bold text-slate-900">{shortUrn(focusedEval.serviceCanonicalId || evalService)}</span>
            <Pill tone={riskTone(focusedEval.riskState)}>{String(focusedEval.riskState || 'UNKNOWN')}</Pill>
          </div>
          {focusedEval.explanationSummary && (
            <p className="mt-1 text-[11px] leading-relaxed text-slate-600">{String(focusedEval.explanationSummary)}</p>
          )}
          {Array.isArray(focusedEval.triggeredRules) && focusedEval.triggeredRules.length > 0 && (
            <div className="mt-1.5 flex flex-wrap gap-1">
              {focusedEval.triggeredRules.map((r: any, idx: number) => (
                <Pill key={`${r.ruleId || idx}`} tone={riskTone(r.severity || focusedEval.riskState)}>
                  {String(r.ruleId)}
                </Pill>
              ))}
            </div>
          )}
        </div>
      )}
      <p className="mb-4 text-xs text-slate-600">
        Submits live telemetry sample to S05 rule evaluator (stale age &gt; 300s automatically holds as UNKNOWN).
      </p>
      <form onSubmit={runEvaluate} className="space-y-3">
        <Field label="Service Canonical ID" htmlFor="evalService">
          <input id="evalService" aria-label="evalService" value={evalService} onChange={(e) => { serviceEditedRef.current = true; setEvalService(e.target.value); }} placeholder="e.g. urn:uacrf:service:payments-gateway" className={INPUT_CLS} required />
        </Field>
        <div className="grid grid-cols-2 gap-2">
          <Field label="SLI Success %" htmlFor="sliValue">
            <input id="sliValue" aria-label="sliValue" value={sliValue} onChange={(e) => setSliValue(e.target.value)} placeholder="e.g. 98.4" className={INPUT_CLS} required />
          </Field>
          <Field label="Age (s)" htmlFor="telemetryAge">
            <input id="telemetryAge" aria-label="telemetryAge" value={telemetryAge} onChange={(e) => setTelemetryAge(e.target.value)} placeholder="0 (stale if >300s)" className={INPUT_CLS} />
          </Field>
        </div>
        <button type="submit" className={`${BTN_PRIMARY} w-full`}>
          Evaluate Control State
        </button>
      </form>

      <div className="mt-5 border-t border-slate-200 pt-4">
        <h3 className="font-display text-sm font-bold text-slate-950">
          Propose Bounded Recovery (S10 OPA)
        </h3>
        <p className="mt-1 mb-3 text-[11px] text-slate-600">
          Queues an OPA-checked action into Approval Inbox for two-person custody before execution.
        </p>
        <form onSubmit={submitProposal} className="space-y-2.5">
          <div className="grid grid-cols-2 gap-2">
            <Field label="Action Type" htmlFor="propActionType">
              <select id="propActionType" value={propActionType} onChange={(e) => setPropActionType(e.target.value)} className={INPUT_CLS}>
                <option value="TRAFFIC_SHIFT_ROLLBACK">Traffic Shift / Failover</option>
                <option value="K8S_ROLLBACK_DEPLOYMENT">Kubernetes Rollback</option>
                <option value="CLOUD_CAPACITY_SCALE">Cloud Capacity Scale-Out</option>
                <option value="AWS_ECS_ROLLBACK">AWS ECS Rollback</option>
                <option value="CLOUD_RUN_TRAFFIC_SPLIT">GCP Cloud Run Traffic Split</option>
                <option value="OCI_BACKEND_DRAIN">OCI Backend Drain</option>
              </select>
            </Field>
            <Field label="Blast Radius" htmlFor="propBlastRadius">
              <input id="propBlastRadius" type="number" min="1" max="50" value={propBlastRadius} onChange={(e) => setPropBlastRadius(e.target.value)} className={INPUT_CLS} required />
            </Field>
          </div>
          <Field label="Target Version / Standby Route" htmlFor="propTargetVersion">
            <input id="propTargetVersion" value={propTargetVersion} onChange={(e) => setPropTargetVersion(e.target.value)} placeholder="e.g. standby-us-west-2" className={INPUT_CLS} />
          </Field>
          <Field label="Proposal Summary" htmlFor="propSummary">
            <input id="propSummary" value={propSummary} onChange={(e) => setPropSummary(e.target.value)} placeholder="e.g. Shift checkout traffic away from throttled zone" className={INPUT_CLS} required />
          </Field>
          <label className="flex items-center gap-2 text-xs text-slate-700">
            <input type="checkbox" checked={propReversible} onChange={(e) => setPropReversible(e.target.checked)} className="h-3.5 w-3.5 rounded border-slate-300" />
            <span>Action is reversible (baseline.rego requires reversible actions)</span>
          </label>
          <button type="submit" className={`${BTN_EMERALD} w-full`}>
            Propose Bounded Recovery →
          </button>
        </form>
      </div>
    </Card>
  );

  const heatmapBlock = (
    <Card className="mb-6 min-w-0 p-5">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="font-display text-base font-bold text-slate-950">
            Multi-Service Fleet &amp; Journey Portfolio Heatmap
          </h2>
          <p className="text-xs text-slate-600">
            Click any service tile to populate the SLI Evaluator or filter by cloud/application group.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          {uniqueDomains.map((dom) => (
            <button
              key={dom}
              type="button"
              onClick={() => setDomainFilter(dom)}
              className={`rounded-full border px-2.5 py-0.5 text-[11px] font-semibold transition ${
                domainFilter === dom
                  ? 'border-slate-950 bg-slate-950 text-white'
                  : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
              }`}
            >
              {dom === 'ALL' ? `All (${fleetRows.length})` : dom}
            </button>
          ))}
          <Pill tone="slate">{fleetSummary.journeys} Customer Journeys</Pill>
        </div>
      </div>

      {journeyHealthRows.length > 0 && (
        <div className="mb-4 rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
          <div className="mb-2 flex items-center justify-between text-xs">
            <span className="font-bold text-slate-900">Customer Journey Business Exposure Rollup ({journeyHealthRows.length})</span>
            <Link to="/journeys" className="font-semibold text-emerald-700 hover:underline">Edit Steps &amp; Impact →</Link>
          </div>
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
            {journeyHealthRows.map((jr) => (
              <Link
                key={String(jr.journeyId)}
                to={`/journeys/${String(jr.journeyId)}`}
                className="flex min-w-0 flex-col justify-between rounded-xl border border-slate-200 bg-white p-3 text-xs transition hover:border-emerald-400"
              >
                <div className="flex min-w-0 items-start justify-between gap-2">
                  <div className="min-w-0 flex-1">
                    <div className="truncate font-bold text-slate-950">{String(jr.name)}</div>
                    <div className="text-[11px] text-slate-500">
                      {String(jr.capabilityCount ?? 0)} services · P5: {String(jr.pathPosture || 'UNASSESSED')}
                    </div>
                  </div>
                  <Pill tone={riskTone(jr.riskState)}>{String(jr.riskState || 'UNKNOWN')}</Pill>
                </div>
                {(jr.affectedPopulation || jr.businessToleranceValue != null) && (
                  <div className="mt-2 border-t border-slate-100 pt-1.5 text-[11px] text-slate-600">
                    {jr.businessToleranceValue != null ? `${jr.businessToleranceValue} ${jr.businessToleranceUnit || ''}` : ''}
                    {jr.affectedPopulation ? ` · ${String(jr.affectedPopulation)}` : ''}
                  </div>
                )}
              </Link>
            ))}
          </div>
        </div>
      )}

      {visibleFleet.length === 0 ? (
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
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {visibleFleet.map((row) => (
            <button
              key={String(row.canonicalId)}
              type="button"
              onClick={() => {
                serviceEditedRef.current = true;
                setEvalService(String(row.canonicalId));
                if (row.observedSliValue != null && row.observedSliValue !== '--') {
                  setSliValue(String(row.observedSliValue));
                }
                setTelemetryAge('5');
              }}
              className={`flex min-w-0 flex-col justify-between rounded-xl border p-3.5 text-left transition hover:border-emerald-400 hover:bg-white ${
                evalService === String(row.canonicalId) ? 'border-emerald-500 bg-emerald-50/40 ring-1 ring-emerald-500/40' : 'border-slate-200 bg-slate-50/70'
              }`}
            >
              <div className="flex min-w-0 items-start justify-between gap-2">
                <div className="min-w-0 flex-1">
                  <div className="truncate text-sm font-bold text-slate-950">{String(row.name)}</div>
                  <div className="mt-0.5 flex min-w-0 items-center gap-1.5 text-[11px] text-slate-500">
                    <span className="shrink-0 rounded bg-slate-200/70 px-1.5 py-0.2 font-semibold text-slate-700">{String(row.domain || 'Core')}</span>
                    <span className="font-mono-code min-w-0 truncate" title={String(row.canonicalId)}>{shortUrn(row.canonicalId)}</span>
                  </div>
                </div>
                <div className="flex flex-col items-end gap-1">
                  <Pill tone={riskTone(row.riskState)}>{String(row.riskState)}</Pill>
                  {row.triggeredRule && <span className="font-mono-code text-[10px] font-semibold text-slate-500">{String(row.triggeredRule)}</span>}
                </div>
              </div>
              <div className="mt-3 flex min-w-0 items-center justify-between gap-2 border-t border-slate-200/80 pt-2 text-[11px] text-slate-600">
                <span className="shrink-0">SLI: <strong className="text-slate-950">{String(row.observedSliValue)}</strong></span>
                <span className="min-w-0 truncate">{String(row.journeyName)}</span>
              </div>
            </button>
          ))}
        </div>
      )}
    </Card>
  );

  return (
    <div>
      <PageHeader
        eyebrow="Real-Time Health & Approval Gate"
        title={data.approvalsMode ? 'Pending Approvals · Two-Person Approval Inbox' : 'Live Health & Alerts (Control)'}
        subtitle="Strict Zero-Assumption safety: missing or stale metrics turn amber (UNKNOWN) so nothing acts blindly. Production fixes require a second person to review before running."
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
          note={evaluations.length === 0 ? 'Awaiting verified telemetry' : shortUrn(evaluation.serviceCanonicalId)}
          tone={riskTone(evaluation.riskState)}
        />
      </div>

      {data.approvalsMode ? (
        <>
          <div className="mb-6 grid gap-6 lg:grid-cols-12">
            {proposalsBlock}
            {evaluatorBlock}
          </div>
          <Card className="mb-6 min-w-0 p-5">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-display text-base font-bold text-slate-950">
                  Controlled Break-Glass Escalation (FR-APR-002 · Max 120m TTL)
                </h2>
                <p className="text-xs text-slate-600">
                  Requires verified step-up MFA and locks a mandatory post-incident review record.
                </p>
              </div>
              <Pill tone="amber">{breakGlassGrants.length} Grant(s)</Pill>
            </div>
            <div className="grid gap-5 lg:grid-cols-12">
              <form onSubmit={submitBreakGlass} className="space-y-2.5 text-xs lg:col-span-5">
                <div className="grid grid-cols-3 gap-2">
                  <div className="col-span-2">
                    <Field label="Emergency Justification" htmlFor="bgJustifInput">
                      <input id="bgJustifInput" value={bgJustif} onChange={(e) => setBgJustif(e.target.value)} placeholder="e.g. P0 checkout outage failover" className={INPUT_CLS} required />
                    </Field>
                  </div>
                  <Field label="TTL (min)" htmlFor="bgTtlInput">
                    <input id="bgTtlInput" type="number" min="1" max="120" value={bgTtl} onChange={(e) => setBgTtl(e.target.value)} className={INPUT_CLS} required />
                  </Field>
                </div>
                <label className="flex items-center gap-2 font-medium text-slate-800">
                  <input id="bgMfaChk" type="checkbox" checked={bgMfa} onChange={(e) => setBgMfa(e.target.checked)} className="h-4 w-4 rounded border-slate-300" />
                  Step-Up Hardware MFA Verified
                </label>
                <button type="submit" className={BTN_DANGER}>
                  Issue Break-Glass JWS
                </button>
              </form>
              <div className="space-y-2 text-xs lg:col-span-7">
                {breakGlassGrants.length === 0 ? (
                  <p className="rounded-xl border border-slate-200 bg-slate-50 p-3 text-slate-600">
                    No break-glass grants issued in this workspace.
                  </p>
                ) : (
                  breakGlassGrants.slice(0, 4).map((g) => (
                    <div key={String(g.breakGlassId)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50/50 p-2.5">
                      <div>
                        <span className="font-bold text-slate-950">{formatEnumLabel(g.actionType)}</span> · {shortUrn(g.serviceCanonicalId)}
                        <div className="text-[11px] text-slate-600">{String(g.justification)} · Expires {formatIso(g.expiresAt)}</div>
                      </div>
                      <Pill tone="amber">{String(g.postIncidentReviewStatus || 'PENDING')}</Pill>
                    </div>
                  ))
                )}
              </div>
            </div>
          </Card>
          <Card className="min-w-0 p-4">
            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
              <span className="text-slate-600">
                Showing two-person recovery proposals &amp; single-use JWS authorizations for{' '}
                <strong className="text-slate-950">{String(bootstrap.activeEnvironment?.name || 'Active Environment')}</strong>.
              </span>
              <Link to="/control" className="font-semibold text-emerald-700 hover:underline">
                View Full Multi-Service Fleet &amp; Journey Heatmap ({fleetSummary.total}) →
              </Link>
            </div>
          </Card>
        </>
      ) : (
        <>
          {heatmapBlock}
          <div className="mb-6 grid gap-6 lg:grid-cols-12">
            {evaluatorBlock}
            {proposalsBlock}
          </div>
          <Card className="min-w-0 p-5">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-display text-base font-bold text-slate-950">
                  SLO Objective Import Conflict Preview ({importConflicts.length})
                </h2>
                <p className="text-xs text-slate-600">
                  Detect conflicting Prometheus/Datadog SLO targets before overwriting Core protection thresholds.
                </p>
              </div>
            </div>
            <div className="grid gap-5 lg:grid-cols-12">
              <form onSubmit={previewObjectiveImport} className="grid grid-cols-3 gap-2 text-xs lg:col-span-5">
                <Field label="SLI Name" htmlFor="impSliInput">
                  <input id="impSliInput" value={impSliName} onChange={(e) => setImpSliName(e.target.value)} className={INPUT_CLS} required />
                </Field>
                <Field label="Local %" htmlFor="impLocalInput">
                  <input id="impLocalInput" type="number" step="0.01" value={impLocalTarget} onChange={(e) => setImpLocalTarget(e.target.value)} className={INPUT_CLS} required />
                </Field>
                <Field label="Imported %" htmlFor="impIncomingInput">
                  <input id="impIncomingInput" type="number" step="0.01" value={impIncomingTarget} onChange={(e) => setImpIncomingTarget(e.target.value)} className={INPUT_CLS} required />
                </Field>
                <div className="col-span-3">
                  <button type="submit" className={BTN_SECONDARY}>Preview SLO Import Conflict</button>
                </div>
              </form>
              <div className="space-y-2 text-xs lg:col-span-7">
                {importConflicts.length === 0 ? (
                  <p className="rounded-xl border border-slate-200 bg-slate-50 p-3 text-slate-600">
                    No objective import conflicts queued.
                  </p>
                ) : (
                  importConflicts.slice(0, 4).map((c) => (
                    <div key={String(c.conflictId)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-2.5">
                      <div>
                        <span className="font-bold text-slate-950">{String(c.sliName)}</span> · Local {String(c.localSloTarget)}% vs Imported {String(c.incomingSloTarget)}%
                        <div className="text-[11px] text-slate-500">{shortUrn(c.serviceCanonicalId)} · {String(c.resolutionStrategy || 'PENDING')}</div>
                      </div>
                      {(!c.resolutionStrategy || String(c.resolutionStrategy) === 'CONFLICT_DETECTED' || String(c.resolutionStrategy) === 'PENDING') && (
                        <div className="flex gap-1.5">
                          <button type="button" onClick={() => resolveImportConflict(String(c.conflictId), 'KEEP_STRICTER')} className={BTN_EMERALD}>
                            Keep Stricter
                          </button>
                          <button type="button" onClick={() => resolveImportConflict(String(c.conflictId), 'ACCEPT_INCOMING')} className={BTN_SECONDARY}>
                            Accept Imported
                          </button>
                        </div>
                      )}
                    </div>
                  ))
                )}
              </div>
            </div>
          </Card>
        </>
      )}

      <SlideOverDrawer
        open={Boolean(inspectProposal)}
        onOpenChange={(v) => !v && setInspectProposal(null)}
        title={String(inspectProposal?.summaryTitle || 'Proposal Details')}
        description="P1–P7 Governance Audit Payload & Topology Digest Binding"
      >
        {inspectProposal && (
          <div className="space-y-3 text-xs">
            <div className="grid grid-cols-2 gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div>
                <div className="text-[11px] font-semibold text-slate-500">Target Service</div>
                <div className="font-mono-code mt-0.5 font-semibold text-slate-950">{String(inspectProposal.serviceCanonicalId)}</div>
              </div>
              <div>
                <div className="text-[11px] font-semibold text-slate-500">Action Type</div>
                <div className="mt-0.5 font-semibold text-slate-950">{formatEnumLabel(inspectProposal.actionType)}</div>
              </div>
              <div>
                <div className="text-[11px] font-semibold text-slate-500">Policy Outcome</div>
                <div className="mt-1"><Pill tone={riskTone(inspectProposal.policyOutcome)}>{formatEnumLabel(inspectProposal.policyOutcome)}</Pill></div>
              </div>
              <div>
                <div className="text-[11px] font-semibold text-slate-500">Approval Status</div>
                <div className="mt-1"><Pill tone={riskTone(inspectProposal.approvalStatus)}>{formatEnumLabel(inspectProposal.approvalStatus)}</Pill></div>
              </div>
              <div className="col-span-2">
                <div className="text-[11px] font-semibold text-slate-500">Subgraph Digest &amp; Proposal ID</div>
                <div className="font-mono-code mt-0.5 truncate text-slate-700">{String(inspectProposal.subgraphDigest)}</div>
                <div className="font-mono-code truncate text-[10px] text-slate-500">{String(inspectProposal.proposalId)}</div>
              </div>
            </div>
            <RawJsonToggle data={inspectProposal} />
          </div>
        )}
      </SlideOverDrawer>

      <ConfirmDialog
        open={Boolean(rejectTarget)}
        onOpenChange={(v) => !v && setRejectTarget(null)}
        title="Reject Recovery Proposal"
        description={`Confirm independent rejection for ${String(rejectTarget?.summaryTitle || shortUrn(rejectTarget?.serviceCanonicalId))}. This decision is immutably logged under two-person separation of duties.`}
        confirmLabel="Confirm Rejection"
        danger
        reasonLabel="Rejection Rationale (Logged in Audit Ledger)"
        reasonValue={rejectReason}
        onReasonChange={setRejectReason}
        onConfirm={() => rejectTarget && decideProposal(String(rejectTarget.proposalId), 'REJECT', rejectReason)}
      />
    </div>
  );
}

export function RecoverPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const executions: any[] = data.executions || [];
  const authorizations: any[] = data.authorizations || [];
  const proposals: any[] = data.proposals || [];
  const evaluations: any[] = data.evaluations || [];
  const proposalById = new Map(proposals.map((p) => [String(p.proposalId || ''), p]));
  const evalByService = new Map<string, any>();
  for (const ev of evaluations) {
    const cid = String(ev.serviceCanonicalId || '');
    if (cid && !evalByService.has(cid)) {
      evalByService.set(cid, ev);
    }
  }
  const consumedAuthIds = new Set(
    executions.map((ex) => String(ex.authorizationId || '')).filter(Boolean),
  );
  const consumedNonces = new Set(
    executions.map((ex) => String(ex.nonce || '')).filter(Boolean),
  );
  const killSwitch = data.killSwitch || {};
  const liveMode = data.liveMode || {};
  const killActive = Boolean(killSwitch.active);
  const liveEnabled =
    String(liveMode.effectiveMode || '').toUpperCase() === 'LIVE_ENABLED' ||
    Boolean(liveMode.tenantToggleEnabled);
  const [confirmKillOpen, setConfirmKillOpen] = useState(false);
  const [confirmLiveOpen, setConfirmLiveOpen] = useState(false);
  const [killReason, setKillReason] = useState('');
  const [simulateProbeFailure, setSimulateProbeFailure] = useState(false);
  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    setNowMs(Date.now());
    const id = window.setInterval(() => setNowMs(Date.now()), 15_000);
    return () => window.clearInterval(id);
  }, [authorizations.length]);

  async function toggleKillSwitch() {
    const res = await edgePost('/v1/recovery/kill-switch', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      active: !killActive,
      reason: !killActive ? killReason || 'Operator emergency brake engaged' : 'Operator cleared kill switch',
      updatedBy: bootstrap.actorName || 'Operator',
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
      enabled: !liveEnabled,
      updatedBy: bootstrap.actorName || 'Operator',
      reason: 'Operator execution mode toggle via UX01',
    });
    if (res.ok) {
      onNotify('info', `Execution policy updated (${res.data?.effectiveMode || (!liveEnabled ? 'LIVE_ENABLED' : 'DRY_RUN_SIMULATED')}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to toggle live mode');
    }
  }

  async function executeAuth(authRecord: Record<string, any>) {
    const env = authRecord.envelope || {};
    const targetCid = String(
      (Array.isArray(env.targetCanonicalIds) && env.targetCanonicalIds[0]) ||
        authRecord.serviceCanonicalId ||
        'urn:uacrf:svc:checkout',
    );
    const matchingProposal = proposals.find(
      (p) =>
        String(p.serviceCanonicalId || '') === targetCid &&
        String(p.actionType || '') === String(env.actionType || authRecord.actionType || ''),
    );
    const adapterKey = String(
      env.audience || authRecord.audience || resolveAdapterKey(env.actionType || authRecord.actionType),
    );
    const resolvedTargetVersion = String(
      env.targetVersion || authRecord.targetVersion || matchingProposal?.targetVersion || 'standby-verified',
    );
    const res = await edgePost('/v1/recovery/executions', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      authorization: env,
      requestedTargetCanonicalId: targetCid,
      requestedTargetVersion: resolvedTargetVersion,
      adapterKey,
      executedBy: bootstrap.actorName || 'Operator',
      simulateProbeFailure,
      previousVersion: 'primary-baseline',
    });
    if (res.ok) {
      onNotify('success', `Triggered S11 recovery workflow via ${adapterKey}: ${res.data?.workflowState || 'STARTED'} (${res.data?.hitlStatus || 'DRY_RUN_SIMULATED'})`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Recovery execution blocked');
    }
  }

  async function confirmHitl(executionId: string, decision: 'CONFIRM' | 'ABORT', serviceCanonicalId?: string) {
    const outcome = decision === 'CONFIRM' ? 'EXECUTED_AND_VERIFIED' : 'ROLLED_BACK_MANUALLY';
    const liveEval = serviceCanonicalId ? evalByService.get(String(serviceCanonicalId)) : undefined;
    const liveSli = liveEval?.observedSliValue != null ? `${liveEval.observedSliValue}%` : 'n/a';
    const liveRisk = liveEval?.riskState ? String(liveEval.riskState) : 'UNKNOWN';
    const healthSummary =
      decision === 'CONFIRM'
        ? `Observed S05 state=${liveRisk} (SLI=${liveSli}) at HITL verification`
        : `Aborted by operator review (S05 state=${liveRisk}, SLI=${liveSli})`;
    const res = await edgePost(`/v1/recovery/executions/${executionId}/confirm-manual`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      confirmedBy: bootstrap.actorName || 'Operator',
      outcome,
      observedHealthSummary: healthSummary,
      verificationNotes: `HITL ${outcome} recorded in UX01 Recover Console`,
    });
    if (res.ok) {
      onNotify('success', `HITL ${outcome} processed cleanly.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'HITL signal failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Safe Recovery Execution & Emergency Brake"
        title="Safe Recovery & Kill Switch Console"
        subtitle="Runs in Safe Simulation (DRY_RUN_SIMULATED) by default so nothing changes live cloud workloads unless confirmed and verified across health checks."
        actions={
          <>
            <button type="button" onClick={() => setConfirmLiveOpen(true)} className={BTN_SECONDARY}>
              {liveEnabled ? <Unlock className="h-3.5 w-3.5 text-blue-600" /> : <Lock className="h-3.5 w-3.5" />}
              {liveEnabled ? 'Mode: LIVE_ENABLED' : 'Safe Simulation: DRY_RUN_SIMULATED'}
            </button>
            <button
              type="button"
              onClick={() => setConfirmKillOpen(true)}
              className={killActive ? BTN_EMERALD : BTN_DANGER}
            >
              <ShieldAlert className="h-3.5 w-3.5" />
              {killActive ? 'Clear Kill Switch' : 'Engage Global Kill Switch'}
            </button>
          </>
        }
      />

      <ConfirmDialog
        open={confirmKillOpen}
        onOpenChange={setConfirmKillOpen}
        title={killActive ? 'Clear Global Kill Switch' : 'Engage Global Kill Switch'}
        description={
          killActive
            ? 'Re-enables policy-authorized durable recovery workflows across this workspace.'
            : 'Immediately blocks all mutating recovery executions in this environment across Temporal and cloud adapters.'
        }
        confirmLabel={killActive ? 'Clear Kill Switch' : 'Engage Kill Switch'}
        danger={!killActive}
        reasonLabel={!killActive ? 'Emergency Stop Reason' : undefined}
        reasonValue={!killActive ? killReason : undefined}
        onReasonChange={!killActive ? setKillReason : undefined}
        onConfirm={toggleKillSwitch}
      />

      <ConfirmDialog
        open={confirmLiveOpen}
        onOpenChange={setConfirmLiveOpen}
        title={liveEnabled ? 'Revert to DRY_RUN_SIMULATED' : 'Enable LIVE Cloud Adapter Execution'}
        description={
          liveEnabled
            ? 'All subsequent recovery workflows will simulate actions without mutating cloud targets.'
            : 'Arming LIVE_ENABLED permits approved P3 single-use tokens to mutate target cloud resources (requires valid NFR-SEC-003 IAM roles).'
        }
        confirmLabel={liveEnabled ? 'Switch to Dry-Run' : 'Enable Live Execution'}
        danger={!liveEnabled}
        onConfirm={toggleLiveMode}
      />

      {killActive && (
        <div className="mb-6 rounded-xl border-2 border-rose-300 bg-rose-50 p-4 text-sm font-semibold text-rose-950">
          GLOBAL KILL SWITCH ACTIVE — All mutating recovery executions are halted immediately.
        </div>
      )}

      <Card className="mb-6 p-4">
        <div className="mb-2 flex flex-wrap items-center justify-between gap-2 text-xs">
          <span className="font-bold text-slate-950">Patent 6 · 8-Layer Post-Action Verification Gate (Standby &amp; Execution)</span>
          <span className="text-[11px] text-slate-500">Mandatory layers trigger automatic Temporal compensation if degraded</span>
        </div>
        <div className="grid grid-cols-2 gap-2 text-[11px] sm:grid-cols-4 lg:grid-cols-8">
          {[
            '1. Infra (S03)',
            '2. Graph (S06)',
            '3. App SLO (S05)',
            '4. Evidence (S04)',
            '5. OPA Gate (S10)',
            '6. AI Guard (S09)',
            '7. SLO Budget',
            '8. Journey Probe',
          ].map((layer) => (
            <div key={layer} className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 font-semibold text-slate-700">
              {layer}
            </div>
          ))}
        </div>
      </Card>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-display text-base font-bold text-slate-950">
              Authorized Bounded Envelopes ({authorizations.length})
            </h2>
            <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] font-medium text-slate-700">
              <input
                type="checkbox"
                checked={simulateProbeFailure}
                onChange={(e) => setSimulateProbeFailure(e.target.checked)}
                className="h-3.5 w-3.5 rounded accent-rose-600"
              />
              Simulate Probe Failure
            </label>
          </div>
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
              {authorizations.map((a) => {
                const env = a.envelope || {};
                const matchedProp = proposalById.get(String(a.proposalId || ''));
                const targetCid = String(
                  env.targetCanonicalIds?.[0] || a.serviceCanonicalId || matchedProp?.serviceCanonicalId || 'Unbound Target',
                );
                const actionLabel = formatEnumLabel(String(env.actionType || a.actionType || 'RECOVERY_ACTION'));
                const summaryTitle = String(matchedProp?.summaryTitle || actionLabel);
                const targetRoute = String(env.targetVersion || a.targetVersion || matchedProp?.targetVersion || 'standby-verified');
                const blastCount = matchedProp?.blastRadiusCount ?? (Array.isArray(env.targetCanonicalIds) ? env.targetCanonicalIds.length : 1);
                const isConsumed =
                  Boolean(a.consumed) ||
                  consumedAuthIds.has(String(a.authorizationId || '')) ||
                  consumedNonces.has(String(a.nonce || env.nonce || ''));
                const rawExpires = a.expiresAt || env.expiresAt;
                const expiresMs = rawExpires ? Date.parse(String(rawExpires)) : NaN;
                const isExpired = !isConsumed && Number.isFinite(expiresMs) && expiresMs <= nowMs;
                const isDisabled = isConsumed || isExpired;
                const statusLabel = isConsumed
                  ? 'CONSUMED'
                  : isExpired
                    ? 'EXPIRED'
                    : String(a.status || 'ISSUED');
                const decisionBadge = a.deltaClassification || env.policyDecisionId;
                return (
                  <div key={String(a.authorizationId)} className="rounded-xl border border-slate-200 p-3.5 text-xs">
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="truncate font-bold text-slate-950">{summaryTitle}</div>
                        <div className="font-mono-code mt-0.5 text-[11px] text-slate-600" title={targetCid}>
                          {shortUrn(targetCid)}
                        </div>
                      </div>
                      <Pill tone={riskTone(statusLabel)}>{statusLabel}</Pill>
                    </div>
                    <div className="mt-1.5 flex flex-wrap items-center gap-x-2 text-slate-600">
                      <span>Action: <strong className="text-slate-900">{actionLabel}</strong></span>
                      <span>·</span>
                      <span>Route: <strong className="text-slate-900">{targetRoute}</strong></span>
                      <span>·</span>
                      <span>Blast: {String(blastCount)}</span>
                      <span>·</span>
                      <span>Expires: {formatIso(a.expiresAt)}</span>
                      {decisionBadge && (
                        <>
                          <span>·</span>
                          <span className="font-mono-code text-[10px] text-slate-500">{String(decisionBadge)}</span>
                        </>
                      )}
                    </div>
                    <button
                      type="button"
                      disabled={isDisabled}
                      onClick={() => executeAuth(a)}
                      className={`${BTN_PRIMARY} mt-2.5 w-full`}
                    >
                      <Play className="h-3.5 w-3.5" />{' '}
                      {isConsumed
                        ? 'Single-Use Nonce Consumed'
                        : isExpired
                          ? 'Authorization Window Expired (Re-Mint in Control)'
                          : 'Dispatch Durable Recovery Workflow'}
                    </button>
                  </div>
                );
              })}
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
              {executions.map((ex) => {
                const execState = String(ex.workflowState || ex.executionStatus || 'VALIDATED');
                const hitlState = String(ex.hitlStatus || '');
                const awaitingHitl =
                  hitlState === 'PROPOSED_AWAITING_HUMAN' || execState === 'AWAITING_HITL';
                return (
                <div key={String(ex.executionId)} className="rounded-xl border border-slate-200 p-3.5 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold text-slate-950">{String(ex.serviceCanonicalId || ex.executionId)}</span>
                    <div className="flex flex-wrap items-center gap-1.5">
                      <Pill tone={riskTone(ex.executionMode)}>{String(ex.executionMode || 'DRY_RUN_SIMULATED')}</Pill>
                      {hitlState && <Pill tone={riskTone(hitlState)}>{formatEnumLabel(hitlState)}</Pill>}
                      <Pill tone={riskTone(execState)}>{formatEnumLabel(execState)}</Pill>
                    </div>
                  </div>
                  <div className="mt-1 text-slate-600">
                    Action: {formatEnumLabel(ex.actionType || 'RECOVERY')} · Adapter: {String(ex.adapterKey || 'dry-run')} · Started {formatIso(ex.startedAt)}
                  </div>
                  {ex.adapterOutput && (
                    <div className="mt-1.5 rounded-lg bg-slate-50 px-2.5 py-1.5 text-[11px] text-slate-700">
                      {String(ex.adapterOutput)}
                    </div>
                  )}
                  {Array.isArray(ex.validationSteps) && ex.validationSteps.length > 0 && (
                    <div className="mt-2.5 rounded-lg border border-slate-200 bg-slate-50/70 p-2.5">
                      <div className="mb-1.5 flex flex-wrap items-center justify-between gap-2 text-[10px] font-semibold tracking-wider text-slate-600 uppercase">
                        <span>P6 8-Layer Verification Gate</span>
                        {ex.compensated && (
                          <span className="rounded-full border border-amber-300 bg-amber-50 px-2 py-0.5 text-amber-800">
                            Automatic Compensation Rollback Executed
                          </span>
                        )}
                      </div>
                      <div className="grid gap-1.5 sm:grid-cols-2 lg:grid-cols-4">
                        {ex.validationSteps.map((step: any, idx: number) => (
                          <div
                            key={`${ex.executionId}-step-${idx}`}
                            title={String(step.detail || '')}
                            className={`rounded-md border px-2 py-1.5 text-[10px] ${
                              step.passed
                                ? 'border-emerald-200 bg-emerald-50/70 text-emerald-900'
                                : step.mandatory === false
                                  ? 'border-amber-200 bg-amber-50 text-amber-900'
                                  : 'border-rose-200 bg-rose-50 text-rose-900'
                            }`}
                          >
                            <div className="flex items-center justify-between gap-1 font-bold">
                              <span className="truncate">{String(step.layer || `L${idx + 1}`)}</span>
                              <span>{step.passed ? 'PASS' : step.mandatory === false ? 'WARN' : 'FAIL'}</span>
                            </div>
                            <div className="mt-0.5 truncate text-[9.5px] opacity-80">
                              {String(step.probeName || '')}
                              {step.mandatory === false ? ' · optional' : ''}
                            </div>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                  {awaitingHitl && (() => {
                    const liveEv = evalByService.get(String(ex.serviceCanonicalId || ''));
                    const liveRisk = String(liveEv?.riskState || '');
                    const liveSli = liveEv?.observedSliValue;
                    const stillDegraded = liveRisk === 'CRITICAL' || liveRisk === 'AT_RISK' || liveRisk === 'ELEVATED';
                    return (
                      <div className="mt-3 space-y-2">
                        {liveEv && (
                          <div className={`rounded-lg border px-2.5 py-1.5 text-[11px] ${stillDegraded ? 'border-amber-200 bg-amber-50 text-amber-900' : 'border-emerald-200 bg-emerald-50 text-emerald-900'}`}>
                            Live S05 Health for {shortUrn(ex.serviceCanonicalId)}: <strong>{liveRisk || 'UNKNOWN'}</strong>
                            {liveSli != null ? ` (SLI ${liveSli}%)` : ''}{' '}
                            {stillDegraded ? '— fault condition still active; restore service health or confirm only if mitigated out-of-band.' : '— healthy post-recovery telemetry observed.'}
                          </div>
                        )}
                        <div className="flex flex-wrap gap-2">
                          <button
                            type="button"
                            onClick={() => confirmHitl(String(ex.executionId), 'CONFIRM', String(ex.serviceCanonicalId || ''))}
                            className={BTN_EMERALD}
                          >
                            Confirm &amp; Verify Against S05 Health
                          </button>
                          <button
                            type="button"
                            onClick={() => confirmHitl(String(ex.executionId), 'ABORT', String(ex.serviceCanonicalId || ''))}
                            className={BTN_DANGER}
                          >
                            Abort &amp; Compensate
                          </button>
                        </div>
                      </div>
                    );
                  })()}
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
