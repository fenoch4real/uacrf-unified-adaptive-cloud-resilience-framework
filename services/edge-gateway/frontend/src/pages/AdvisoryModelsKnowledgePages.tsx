import React, { useState } from 'react';
import { edgePost, formatEnumLabel, formatIso, riskTone } from '../lib/api';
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
  const services: any[] = data.services || [];
  const advisoryConfig = data.advisoryConfig || data.toggle || {};
  const advisoryEnabled = Boolean(advisoryConfig.advisoryEnabled ?? advisoryConfig.enabled);
  const [promptGoal, setPromptGoal] = useState('');
  const [contextRef, setContextRef] = useState(
    String(services[0]?.canonicalId || ''),
  );

  async function toggleAdvisoryConfig() {
    const next = !advisoryEnabled;
    const res = await edgePost(
      `/v1/advisory/config/toggle?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}&enabled=${next}`,
      {},
    );
    if (res.ok) {
      onNotify('info', next ? 'AI Advisory enabled (read-only P7 mode).' : 'AI Advisory set to deterministic-only.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to update advisory config');
    }
  }

  async function launchAdvisoryRun(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/advisory/runs/coordinated', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      caseCode: `CASE-${Date.now().toString().slice(-6)}`,
      contextRef: contextRef || 'urn:uacrf:service:checkout-api',
      queryPrompt: promptGoal,
      humanReviewer: bootstrap.actorName || 'Platform Operator',
    });
    if (res.ok) {
      onNotify('success', `Coordinated P7 advisory run completed (${res.data?.criticStatus || 'PROPOSED'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Advisory run blocked');
    }
  }

  async function reviewAdvisoryFinding(findingId: string, decision: 'KEEP_FOR_REVIEW' | 'REJECT_DRAFT') {
    const res = await edgePost(`/v1/advisory/findings/${findingId}/review`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      decision,
    });
    if (res.ok) {
      onNotify('success', `Advisory finding disposition saved (${decision}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to review advisory finding');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S09 AI Sandbox · P7 Deterministic Arbitration"
        title="Grounded Advisory Inbox"
        subtitle="AI-generated remediation hypotheses grounded strictly against S04 evidence and S06 graph digests. Never executes infrastructure mutations directly."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <Pill tone={advisoryEnabled ? 'emerald' : 'slate'}>
              {advisoryEnabled ? 'AI Advisory Enabled' : 'Deterministic Only'}
            </Pill>
            <button type="button" onClick={toggleAdvisoryConfig} className={BTN_SECONDARY}>
              {advisoryEnabled ? 'Disable AI Advisory' : 'Enable AI Advisory'}
            </button>
          </div>
        }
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
            <Field label="Target Context / Service Ref" htmlFor="advContextRef">
              <input id="advContextRef" value={contextRef} onChange={(e) => setContextRef(e.target.value)} placeholder="e.g. urn:uacrf:service:checkout-api" className={INPUT_CLS} required />
            </Field>
            <Field label="Triage Hypothesis Goal" htmlFor="advPromptGoal">
              <textarea id="advPromptGoal" aria-label="promptGoal" rows={3} value={promptGoal} onChange={(e) => setPromptGoal(e.target.value)} placeholder="e.g. Validate failover independence across payment KMS keys" className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Generate Grounded Hypotheses</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Advisory Findings ({findings.length})</h2>
          {findings.length === 0 ? (
            <EmptyState title="No Advisory Findings Yet" description="Enable AI Advisory and run a grounded triage or ingest a Traversal AI-SRE webhook to review ranked hypotheses." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {findings.map((f) => (
                <div key={String(f.findingId)} className="rounded-xl border border-slate-200 p-3.5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-bold text-slate-950">{String(f.headline || f.title || f.summary || f.caseCode)}</span>
                    <div className="flex items-center gap-1.5">
                      {f.criticSeverity && <Pill tone={riskTone(f.criticSeverity)}>Critic: {String(f.criticSeverity)}</Pill>}
                      <Pill tone={riskTone(f.reviewDecision || f.status)}>{formatEnumLabel(f.reviewDecision || f.status || 'PROPOSED')}</Pill>
                    </div>
                  </div>
                  <div className="mt-1 text-slate-600">{String(f.findingBody || f.rationale || f.recommendation || '')}</div>
                  {f.criticDissentHeadline && (
                    <div className="mt-2 rounded-lg border border-amber-200 bg-amber-50/70 px-2.5 py-1.5 text-[11px] text-amber-950">
                      <strong>P7 Preserved Critic Dissent:</strong> {String(f.criticDissentHeadline)}
                    </div>
                  )}
                  <div className="mt-2.5 flex flex-wrap gap-2">
                    <button type="button" onClick={() => reviewAdvisoryFinding(String(f.findingId), 'KEEP_FOR_REVIEW')} className={BTN_SECONDARY}>
                      Keep for Human Review
                    </button>
                    <button type="button" onClick={() => reviewAdvisoryFinding(String(f.findingId), 'REJECT_DRAFT')} className={BTN_SECONDARY}>
                      Reject Draft
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function KnowledgePage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const articles: any[] = data.articles || [];
  const learning: any[] = data.learningItems || [];
  const adaptations: any[] = data.adaptations || [];

  const [docTitle, setDocTitle] = useState('');
  const [docCode, setDocCode] = useState('');
  const [docKind, setDocKind] = useState('RUNBOOK');
  const [docSummary, setDocSummary] = useState('');

  const [adaptArtifactType, setAdaptArtifactType] = useState('POLICY_THRESHOLD');
  const [adaptTargetRef, setAdaptTargetRef] = useState('');
  const [adaptRationale, setAdaptRationale] = useState('');
  const [digestInputs, setDigestInputs] = useState<Record<string, string>>({});

  async function submitArticle(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/knowledge/articles', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      docCode: docCode || `KB-${Date.now().toString().slice(-4)}`,
      docKind,
      title: docTitle,
      contentSummary: docSummary,
      authorName: bootstrap.actorName || 'Platform Operator',
    });
    if (res.ok) {
      setDocTitle('');
      setDocSummary('');
      onNotify('success', `Runbook article "${res.data?.title || docTitle}" submitted cleanly.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to submit article');
    }
  }

  async function closeLearning(learningId: string) {
    const digest = (digestInputs[learningId] || '').trim();
    const res = await edgePost(`/v1/learning/items/${learningId}/close`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      verificationDigest: digest || undefined,
    });
    if (res.ok) {
      onNotify('success', 'Learning item closed with verified SHA-256 evidence digest.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Verification digest required to close learning item (409)');
    }
  }

  async function proposeAdaptation(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/adaptations/propose', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      learningId: learning[0]?.learningId || null,
      artifactType: adaptArtifactType,
      targetRef: adaptTargetRef,
      rationale: adaptRationale,
      proposedPayloadJson: JSON.stringify({ proposedBy: bootstrap.actorName || 'Operator' }),
      proposerName: bootstrap.actorName || 'Platform Operator',
      accountableOwnerId: bootstrap.actorId,
    });
    if (res.ok) {
      setAdaptTargetRef('');
      setAdaptRationale('');
      onNotify('success', `Adaptation proposal queued for second-person review (${res.data?.status || 'PROPOSED'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to create adaptation proposal');
    }
  }

  async function decideAdaptation(proposalId: string, decision: 'APPROVE' | 'REJECT') {
    const res = await edgePost(`/v1/adaptations/${proposalId}/decision`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      reviewerName: bootstrap.actorName || 'Peer Reviewer',
      decision,
      decisionNotes: `${decision} via Knowledge governance UI`,
    });
    if (res.ok) {
      onNotify('success', `Adaptation proposal ${decision === 'APPROVE' ? 'approved' : 'rejected'}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Blocked by two-person rule (reviewer != proposer)');
    }
  }

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="S08 Quantitative Knowledge & Adaptation"
        title="Knowledge Base & Dual-Approved Learn -> Adapt"
        subtitle="Submit quarantined runbooks, close post-incident learning items with SHA-256 verification digests, and peer-review policy/runbook adaptations."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Propose Adaptation (Learn -&gt; Adapt)</h2>
          <form onSubmit={proposeAdaptation} className="space-y-2.5 text-xs">
            <Field label="Artifact Type" htmlFor="adaptType">
              <select id="adaptType" value={adaptArtifactType} onChange={(e) => setAdaptArtifactType(e.target.value)} className={INPUT_CLS}>
                <option value="POLICY_THRESHOLD">POLICY_THRESHOLD</option>
                <option value="RUNBOOK">RUNBOOK</option>
                <option value="FAULT_DRILL">FAULT_DRILL</option>
              </select>
            </Field>
            <Field label="Target Rule / Runbook Reference" htmlFor="adaptRef">
              <input id="adaptRef" value={adaptTargetRef} onChange={(e) => setAdaptTargetRef(e.target.value)} placeholder="e.g. APP-SLO-003 or runbook-checkout-failover" className={INPUT_CLS} required />
            </Field>
            <Field label="Rationale & Verification Basis" htmlFor="adaptRationale">
              <textarea id="adaptRationale" rows={2} value={adaptRationale} onChange={(e) => setAdaptRationale(e.target.value)} placeholder="e.g. Tighten latency threshold after Q4 canary degradation drill" className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Submit Adaptation Proposal</button>
          </form>

          <h3 className="font-display mt-6 mb-2.5 border-t border-slate-200 pt-4 text-sm font-bold text-slate-950">
            Submit Runbook / Knowledge Article
          </h3>
          <form onSubmit={submitArticle} className="space-y-2.5 text-xs">
            <div className="grid grid-cols-2 gap-2">
              <Field label="Doc Kind" htmlFor="kbKind">
                <select id="kbKind" value={docKind} onChange={(e) => setDocKind(e.target.value)} className={INPUT_CLS}>
                  <option value="RUNBOOK">RUNBOOK</option>
                  <option value="POSTMORTEM">POSTMORTEM</option>
                  <option value="SOP">SOP</option>
                </select>
              </Field>
              <Field label="Doc Code" htmlFor="kbCode">
                <input id="kbCode" value={docCode} onChange={(e) => setDocCode(e.target.value)} placeholder="e.g. KB-CHK-01" className={INPUT_CLS} />
              </Field>
            </div>
            <Field label="Title" htmlFor="kbTitle">
              <input id="kbTitle" value={docTitle} onChange={(e) => setDocTitle(e.target.value)} placeholder="e.g. Multi-Region KMS Key Rotation Runbook" className={INPUT_CLS} required />
            </Field>
            <Field label="Content Summary" htmlFor="kbSummary">
              <textarea id="kbSummary" rows={2} value={docSummary} onChange={(e) => setDocSummary(e.target.value)} placeholder="Verified failover procedure and pre-checks..." className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_SECONDARY} w-full`}>Submit Quarantined Article</button>
          </form>
        </Card>

        <div className="space-y-6 lg:col-span-7">
          <Card className="p-5">
            <h2 className="font-display mb-3 text-base font-bold text-slate-950">Adaptation Proposals ({adaptations.length})</h2>
            {adaptations.length === 0 ? (
              <EmptyState title="No Adaptation Proposals Yet" description="Draft a threshold, runbook, or drill adaptation using the form beside this queue." />
            ) : (
              <div className="space-y-2.5 text-xs">
                {adaptations.map((a) => (
                  <div key={String(a.proposalId)} className="rounded-xl border border-slate-200 p-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="font-bold text-slate-950">{String(a.artifactType)} · {String(a.targetRef)}</div>
                      <Pill tone={riskTone(a.status)}>{String(a.status)}</Pill>
                    </div>
                    <p className="mt-1 text-slate-600">{String(a.rationale || '')} · Proposer: {String(a.proposerName || '--')}</p>
                    {String(a.status) === 'PROPOSED' && (
                      <div className="mt-2 flex flex-wrap gap-2">
                        <button type="button" onClick={() => decideAdaptation(String(a.proposalId), 'APPROVE')} className={BTN_SECONDARY}>
                          Peer Approve
                        </button>
                        <button type="button" onClick={() => decideAdaptation(String(a.proposalId), 'REJECT')} className={BTN_SECONDARY}>
                          Reject
                        </button>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </Card>

          <Card className="p-5">
            <h2 className="font-display mb-3 text-base font-bold text-slate-950">Action Items ({learning.length}) &amp; Articles ({articles.length})</h2>
            {learning.length === 0 && articles.length === 0 ? (
              <EmptyState title="No Open Learning Items or Articles" description="Submit a runbook article or resolve incident follow-ups cleanly." />
            ) : (
              <div className="space-y-2.5 text-xs">
                {learning.map((l) => {
                  const id = String(l.learningId);
                  return (
                    <div key={id} className="rounded-xl border border-slate-200 p-3">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="font-bold text-slate-950">{String(l.title || l.summary || l.incidentRef)}</div>
                        <Pill tone={riskTone(l.status)}>{String(l.status)}</Pill>
                      </div>
                      {String(l.status) !== 'CLOSED' && (
                        <div className="mt-2 flex flex-wrap items-center gap-2">
                          <input
                            aria-label={`Verification SHA256 digest for ${id}`}
                            value={digestInputs[id] || ''}
                            onChange={(e) => setDigestInputs({ ...digestInputs, [id]: e.target.value })}
                            placeholder="sha256:verification-digest"
                            className="min-w-0 flex-1 rounded-lg border border-slate-200 px-2.5 py-1 text-xs"
                          />
                          <button type="button" onClick={() => closeLearning(id)} className={BTN_SECONDARY}>
                            Close with Digest
                          </button>
                        </div>
                      )}
                    </div>
                  );
                })}
                {articles.map((a) => (
                  <div key={String(a.articleId)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                    <div>
                      <div className="font-bold text-slate-950">{String(a.title)}</div>
                      <div className="text-slate-600">{String(a.docCode || '')} · {String(a.docKind || 'RUNBOOK')}</div>
                    </div>
                    <Pill tone={riskTone(a.status)}>{String(a.status || 'QUARANTINED')}</Pill>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>
      </div>
    </div>
  );
}

export function ModelsPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const models: any[] = data.models || [];
  const policy = data.trainingPolicy || {};
  const tenantTrainingEnabled = Boolean(policy.tenantToggleEnabled ?? policy.trainingEnabled);

  async function toggleTraining() {
    const next = !tenantTrainingEnabled;
    const res = await edgePost('/v1/models/training-policy', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      enabled: next,
      kerasBackend: policy.kerasBackend || 'torch',
      rayWorkers: Number(policy.rayWorkers || 2),
      autoDemoteOnDrift: policy.autoDemoteOnDrift ?? true,
    });
    if (res.ok) {
      onNotify('info', `ML training policy updated (${res.data?.effectiveMode || (next ? 'ENABLED' : 'DISABLED')}).`);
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
          <div className="flex flex-wrap items-center gap-2">
            {policy.effectiveMode && <Pill tone="slate">{String(policy.effectiveMode)}</Pill>}
            <button type="button" onClick={toggleTraining} className={BTN_SECONDARY}>
              Tenant Training: {tenantTrainingEnabled ? 'ENABLED' : 'DISABLED'}
            </button>
          </div>
        }
      />
      <Card className="p-5">
        {models.length === 0 ? (
          <EmptyState title="No ML Model Cards Registered" description="Model cards promoted into shadow evaluation appear here." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {models.map((m, idx) => (
              <div key={String(m.modelCardId || m.modelId || idx)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3">
                <div className="min-w-0">
                  <div className="font-bold text-slate-950">
                    {String(m.modelName)} ({String(m.modelVersion || m.version || 'v1')})
                  </div>
                  <div className="text-slate-600">
                    {String(m.purpose || '')} · Fallback: {String(m.fallbackStrategy || 'DETERMINISTIC_RULES')} · Drift: {String(m.driftScore ?? '--')}
                  </div>
                </div>
                <Pill tone={riskTone(m.promotionStage || m.lifecycleStage)}>{String(m.promotionStage || m.lifecycleStage || 'SHADOW')}</Pill>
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
  const services: any[] = data.services || [];
  const activeEnv = bootstrap.activeEnvironment || {};
  const isProd = Boolean(
    activeEnv.production ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'PRODUCTION' ||
      String(activeEnv.envClass || activeEnv.kind || '').toUpperCase() === 'REGULATED',
  );
  const [expName, setExpName] = useState('');
  const [faultType, setFaultType] = useState('LATENCY_INJECTION');
  const [targetSvc, setTargetSvc] = useState(String(services[0]?.canonicalId || ''));
  const [expBlast, setExpBlast] = useState('');

  async function runExperiment(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/experiments', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      title: expName,
      faultType,
      targetCanonicalId: targetSvc || String(services[0]?.canonicalId || 'urn:uacrf:svc:checkout'),
      maxBlastRadius: Number(expBlast) || 1,
      abortSloThreshold: 98.5,
      simulatedObservedSli: 99.4,
    });
    if (res.ok) {
      onNotify('success', `Chaos experiment "${expName}" logged (${res.data?.status || 'RECORDED'}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to record chaos experiment');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Chaos & Continuous Verification"
        title="Controlled Chaos Experiments"
        subtitle="Audit ledger of formal chaos verification drills; non-production fault drills and multi-cloud testbeds run in the separate Chaos Sandbox."
        actions={
          !isProd && bootstrap.chaosSandboxUrl ? (
            <a
              href={`${bootstrap.chaosSandboxUrl.replace(/\/$/, '')}/?mode=live&tenantId=${encodeURIComponent(bootstrap.tenantId)}&environmentId=${encodeURIComponent(bootstrap.environmentId)}`}
              target="_blank"
              rel="noopener noreferrer"
              className={BTN_SECONDARY}
            >
              Open Chaos Sandbox (:8490) →
            </a>
          ) : undefined
        }
      />

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Log Chaos Experiment</h2>
          <form onSubmit={runExperiment} className="space-y-3 text-xs">
            <Field label="Experiment Title" htmlFor="expName">
              <input id="expName" aria-label="Experiment Title" value={expName} onChange={(e) => setExpName(e.target.value)} placeholder="e.g. Multi-AZ DB Connection Pool Exhaustion Drill" className={INPUT_CLS} required />
            </Field>
            <div className="grid grid-cols-2 gap-2">
              <Field label="Fault Type" htmlFor="expFaultType">
                <select id="expFaultType" value={faultType} onChange={(e) => setFaultType(e.target.value)} className={INPUT_CLS}>
                  <option value="LATENCY_INJECTION">Latency Injection</option>
                  <option value="DB_CONNECTION_EXHAUSTION">DB Pool Exhaustion</option>
                  <option value="ZONE_BLACKHOLE">AZ Blackhole</option>
                  <option value="KMS_THROTTLE">KMS Throttle</option>
                </select>
              </Field>
              <Field label="Max Blast Radius (Services)" htmlFor="expBlast">
                <input id="expBlast" aria-label="Blast Radius Count" type="number" min={1} max={10} value={expBlast} onChange={(e) => setExpBlast(e.target.value)} placeholder="e.g. 1" className={INPUT_CLS} />
              </Field>
            </div>
            <Field label="Target Service Canonical ID" htmlFor="expTargetSvc">
              <input id="expTargetSvc" value={targetSvc} onChange={(e) => setTargetSvc(e.target.value)} placeholder="e.g. urn:uacrf:service:checkout-api" className={INPUT_CLS} required />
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
