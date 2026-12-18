import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle2, Plus, Sparkles } from 'lucide-react';
import { edgePost, formatIso, riskTone } from '../lib/api';
import { PageProps } from './OverviewAndSetupPages';
import {
  BTN_EMERALD,
  BTN_PRIMARY,
  BTN_SECONDARY,
  Card,
  EmptyState,
  INPUT_CLS,
  PageHeader,
  Pill,
} from '../components/UiPrimitives';
import { TopologyFlow } from '../components/TopologyFlow';

export function ServicesPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const services: any[] = data.services || [];
  const candidates: any[] = data.candidates || [];
  const [name, setName] = useState('');
  const [domain, setDomain] = useState('Payments');
  const [criticality, setCriticality] = useState('P1');

  async function createService(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/services', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      canonicalId: `urn:uacrf:svc:${name.toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`,
      name,
      domain,
      criticality,
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', `Service "${name}" registered cleanly.`);
      setName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to register service');
    }
  }

  async function promoteCandidate(cand: any) {
    const res = await edgePost('/v1/services', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      canonicalId: cand.canonicalId,
      name: cand.suggestedName,
      domain: 'Discovered Cloud',
      criticality: 'P1',
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', `Promoted ${cand.suggestedName} into owner-confirmed catalog.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Promotion failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S02 Service & Capability Catalog"
        title="Services & Cloud Promotion Inbox"
        subtitle="Confirm ownership on cloud-discovered workloads before UACRF allows automated recovery proposals."
      />

      <Card id="promotion-inbox" className="mb-6 p-5">
        <div className="mb-3 flex items-center justify-between">
          <div>
            <h2 className="font-display text-base font-bold text-slate-950">
              Discovered in Cloud — Promotion Inbox ({candidates.length})
            </h2>
            <p className="text-xs text-slate-600">
              Candidates observed by S03 telemetry adapters awaiting explicit owner confirmation.
            </p>
          </div>
          <Pill tone="cobalt">1-Click Promote</Pill>
        </div>
        {candidates.length === 0 ? (
          <EmptyState
            title="Promotion Inbox Clear"
            description="No unconfirmed discovered services pending review. Poll AWS, GCP, Azure, OCI, or Prometheus in Connections to detect new candidates."
          />
        ) : (
          <div className="grid gap-3 sm:grid-cols-2">
            {candidates.map((c) => (
              <div key={String(c.canonicalId)} className="flex items-center justify-between gap-3 rounded-xl border border-slate-200 p-3.5 text-xs">
                <div>
                  <div className="font-bold text-slate-950">{String(c.suggestedName)}</div>
                  <div className="font-mono-code text-[11px] text-slate-500">{String(c.canonicalId)}</div>
                  <div className="mt-1 text-slate-600">
                    Providers: {(c.providers || []).join(', ')} · Resources: {String(c.resourceCount)}
                  </div>
                </div>
                <button type="button" onClick={() => promoteCandidate(c)} className={BTN_EMERALD}>
                  <Sparkles className="h-3.5 w-3.5" /> Promote
                </button>
              </div>
            ))}
          </div>
        )}
      </Card>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Register Service</h2>
          <form onSubmit={createService} className="space-y-3">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Service Name</label>
              <input aria-label="name" value={name} onChange={(e) => setName(e.target.value)} className={INPUT_CLS} placeholder="checkout-api" required />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Domain</label>
              <input aria-label="domain" value={domain} onChange={(e) => setDomain(e.target.value)} className={INPUT_CLS} />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Criticality</label>
              <select aria-label="criticality" value={criticality} onChange={(e) => setCriticality(e.target.value)} className={INPUT_CLS}>
                <option value="P0">P0 · Critical</option>
                <option value="P1">P1 · High</option>
                <option value="P2">P2 · Standard</option>
              </select>
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <Plus className="h-3.5 w-3.5" /> Register Owner-Confirmed Service
            </button>
          </form>
        </Card>

        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Registered Services ({services.length})</h2>
          {services.length === 0 ? (
            <EmptyState title="No Services Registered" description="Register a service or promote a cloud discovery candidate." />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">Name</th>
                    <th className="py-2 pr-3">Canonical ID</th>
                    <th className="py-2 pr-3">Domain</th>
                    <th className="py-2">Criticality</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {services.map((s) => (
                    <tr key={String(s.serviceId || s.canonicalId)}>
                      <td className="py-2.5 pr-3 font-semibold text-slate-950">{String(s.name)}</td>
                      <td className="font-mono-code py-2.5 pr-3 text-slate-600">{String(s.canonicalId)}</td>
                      <td className="py-2.5 pr-3">{String(s.domain)}</td>
                      <td className="py-2.5"><Pill tone="slate">{String(s.criticality)}</Pill></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function DependenciesPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const edges: any[] = data.edges || [];
  const discoveredEdges: any[] = data.discoveredEdges || [];
  const sharedResources: any[] = data.sharedResources || [];
  const certifications: any[] = data.certifications || [];
  const [selectedEdge, setSelectedEdge] = useState<any | null>(null);

  async function confirmDiscoveredEdge(edgeId: string) {
    const res = await edgePost(`/v1/graph/edges/${edgeId}/confirm?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`, {});
    if (res.ok) {
      onNotify('success', 'Confirmed edge into S06 sole-writer Neo4j dependency topology.');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Edge confirmation failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S06 Neo4j Sole-Writer · 9-Domain Failure Independence"
        title="Dependency Topology & Path Proof"
        subtitle="Inspect confirmed graph edges alongside unconfirmed discovery observations. Shared control planes across IdP, KMS, and DNS trigger automatic P5 failover warnings."
        actions={
          <Link to="/resources" className={BTN_SECONDARY}>
            Shared Resources Registry
          </Link>
        }
      />

      <Card className="mb-6 p-5">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-display text-base font-bold text-slate-950">Interactive Multi-Cloud Dependency Canvas</h2>
          <div className="flex items-center gap-2 text-xs">
            <Pill tone="emerald">Solid · Confirmed ({edges.length})</Pill>
            <Pill tone="amber">Dashed · Discovered ({discoveredEdges.length})</Pill>
          </div>
        </div>
        <TopologyFlow
          edges={edges}
          discoveredEdges={discoveredEdges}
          sharedResources={sharedResources}
          onSelectEdge={setSelectedEdge}
        />
        {selectedEdge && (
          <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 px-4 py-2.5 text-xs">
            <span>
              Selected: <strong className="font-mono-code">{String(selectedEdge.sourceCanonicalId)}</strong> →{' '}
              <strong className="font-mono-code">{String(selectedEdge.targetCanonicalId)}</strong>
            </span>
            {selectedEdge.edgeId && !selectedEdge.ownerConfirmed && (
              <button type="button" onClick={() => confirmDiscoveredEdge(String(selectedEdge.edgeId))} className={BTN_EMERALD}>
                <CheckCircle2 className="h-3.5 w-3.5" /> Confirm Discovered Edge
              </button>
            )}
          </div>
        )}
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">9-Domain Path Certifications</h2>
          {certifications.length === 0 ? (
            <EmptyState title="No Path Proofs Recorded" description="Run an assessment in Assess & Replay to certify primary vs alternate failover domains." />
          ) : (
            <div className="space-y-2.5">
              {certifications.map((c) => (
                <div key={String(c.certificationId)} className="rounded-xl border border-slate-200 p-3 text-xs">
                  <div className="flex items-center justify-between">
                    <span className="font-mono-code font-semibold">{String(c.journeyCanonicalId || c.serviceCanonicalId)}</span>
                    <Pill tone={riskTone(c.certificationStatus)}>{String(c.certificationStatus)}</Pill>
                  </div>
                  <div className="mt-1 text-slate-600">{String(c.witnessSummary || 'Evaluated 9 failure domains')}</div>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card className="p-5">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Unconfirmed Discovery Edges ({discoveredEdges.length})</h2>
          {discoveredEdges.length === 0 ? (
            <EmptyState title="No Pending Discovery Edges" description="Observed edges from OTel or cloud discovery appear here before promotion." />
          ) : (
            <div className="space-y-2">
              {discoveredEdges.slice(0, 8).map((e) => (
                <div key={String(e.edgeId)} className="flex items-center justify-between gap-2 rounded-xl border border-slate-200 p-2.5 text-xs">
                  <span className="font-mono-code truncate">{String(e.sourceCanonicalId)} → {String(e.targetCanonicalId)}</span>
                  <button type="button" onClick={() => confirmDiscoveredEdge(String(e.edgeId))} className={BTN_SECONDARY}>
                    Confirm
                  </button>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function JourneysPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const journeys: any[] = data.journeys || [];
  const [name, setName] = useState('');
  const [crit, setCrit] = useState('P0');

  async function createJourney(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/customer-journeys', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      name,
      criticality: crit,
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', `Customer journey "${name}" created.`);
      setName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to create journey');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Business Resilience Anchors"
        title="Customer Journeys"
        subtitle="Anchor failover certification, business impact profiles, and SLO budgets to real revenue & regulated flows."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">New Customer Journey</h2>
          <form onSubmit={createJourney} className="space-y-3">
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Journey Name</label>
              <input aria-label="name" value={name} onChange={(e) => setName(e.target.value)} className={INPUT_CLS} placeholder="Card Authorization" required />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">Tier</label>
              <select aria-label="crit" value={crit} onChange={(e) => setCrit(e.target.value)} className={INPUT_CLS}>
                <option value="P0">P0 · Revenue / Regulated Critical</option>
                <option value="P1">P1 · High Priority</option>
                <option value="P2">P2 · Standard</option>
              </select>
            </div>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <Plus className="h-3.5 w-3.5" /> Create Journey
            </button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Registered Journeys ({journeys.length})</h2>
          {journeys.length === 0 ? (
            <EmptyState title="No Customer Journeys Registered" description="Create your first business journey to anchor SLO budgets and path proofs." />
          ) : (
            <div className="grid gap-3 sm:grid-cols-2">
              {journeys.map((j) => (
                <Link
                  key={String(j.journeyId)}
                  to={`/journeys/${String(j.journeyId)}`}
                  className="rounded-xl border border-slate-200 p-4 transition hover:border-emerald-400 hover:bg-emerald-50/30"
                >
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-950">{String(j.name)}</span>
                    <Pill tone="slate">{String(j.criticality || 'P1')}</Pill>
                  </div>
                  <div className="font-mono-code mt-1 text-[11px] text-slate-500">{String(j.canonicalId || j.journeyId)}</div>
                </Link>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function JourneyDetailPage({ data }: PageProps) {
  const j = data.journey || {};
  return (
    <div>
      <PageHeader
        eyebrow="Journey Inspector"
        title={String(j.name || 'Customer Journey')}
        subtitle={String(j.canonicalId || 'Journey steps & resilience profile')}
        actions={<Link to="/journeys" className={BTN_SECONDARY}>← All Journeys</Link>}
      />
      <Card className="p-5">
        <pre tabIndex={0} className="font-mono-code overflow-x-auto rounded-xl bg-slate-950 p-4 text-xs text-emerald-300">
          {JSON.stringify(j, null, 2)}
        </pre>
      </Card>
    </div>
  );
}

export function AgentsPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const agents: any[] = data.agents || [];
  const [agentName, setAgentName] = useState('');

  async function createAgent(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/agent-workloads', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      name: agentName,
      canonicalId: `urn:uacrf:agent:${agentName.toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`,
      ownerName: bootstrap.actorName,
      riskTier: 'HIGH',
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', `Registered AI workload "${agentName}".`);
      setAgentName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to register agent');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="AI Workload Governance"
        title="AI Agents & Autonomous Workloads"
        subtitle="Track model endpoints, tool-calling permissions, and fallback deterministic modes."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Register AI Workload</h2>
          <form onSubmit={createAgent} className="space-y-3">
            <input aria-label="agentName" value={agentName} onChange={(e) => setAgentName(e.target.value)} className={INPUT_CLS} placeholder="fraud-triage-agent" required />
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Register AI Workload</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Registered AI Agents ({agents.length})</h2>
          {agents.length === 0 ? (
            <EmptyState title="No AI Workloads Registered" description="Register agentic workloads to govern model endpoints and prompt-injection fallbacks." />
          ) : (
            <div className="space-y-2 text-xs">
              {agents.map((a) => (
                <div key={String(a.workloadId || a.canonicalId)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                  <div>
                    <div className="font-bold text-slate-950">{String(a.name)}</div>
                    <div className="font-mono-code text-slate-500">{String(a.canonicalId)}</div>
                  </div>
                  <Pill tone={riskTone(a.riskTier)}>{String(a.riskTier || 'GOVERNED')}</Pill>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function ResourcesPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const resources: any[] = data.resources || [];
  const [name, setName] = useState('');
  const [kind, setKind] = useState('KMS_KEY');

  async function createRes(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/shared-resources', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      name,
      resourceKind: kind,
      canonicalId: `urn:uacrf:res:${name.toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`,
      ownerName: bootstrap.actorName,
    }, crypto.randomUUID());
    if (res.ok) {
      onNotify('success', `Shared resource "${name}" tracked.`);
      setName('');
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to register shared resource');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="P5 Shared-Fate Registry"
        title="Shared Infrastructure Resources"
        subtitle="Track KMS keys, identity providers, and DNS control planes that can silently couple primary and failover regions."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Add Shared Resource</h2>
          <form onSubmit={createRes} className="space-y-3">
            <input aria-label="name" value={name} onChange={(e) => setName(e.target.value)} className={INPUT_CLS} placeholder="global-kms-cmk" required />
            <select aria-label="kind" value={kind} onChange={(e) => setKind(e.target.value)} className={INPUT_CLS}>
              <option value="KMS_KEY">KMS_KEY</option>
              <option value="IDP">IDP</option>
              <option value="DNS">DNS</option>
              <option value="SECRET_STORE">SECRET_STORE</option>
            </select>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>Track Resource</button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Tracked Shared Resources ({resources.length})</h2>
          {resources.length === 0 ? (
            <EmptyState title="No Shared Resources Tracked" description="Track shared KMS keys, IdPs, or DNS zones to detect P5 hidden SPOFs." />
          ) : (
            <div className="space-y-2 text-xs">
              {resources.map((r) => (
                <div key={String(r.resourceId || r.canonicalId)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                  <div>
                    <div className="font-bold text-slate-950">{String(r.name)}</div>
                    <div className="font-mono-code text-slate-500">{String(r.canonicalId)}</div>
                  </div>
                  <div className="text-right">
                    <Pill tone="amber">{String(r.resourceKind || 'SHARED')}</Pill>
                    <div className="mt-1 text-[10px] text-slate-500">{formatIso(r.createdAt)}</div>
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

export function AiDependenciesPage({ data }: PageProps) {
  const aspects: any[] = data.aspects || [];
  return (
    <div>
      <PageHeader
        eyebrow="AI Supply-Chain & Model Provenance"
        title="AI Dependencies & Model Aspect Lineage"
        subtitle="Audit upstream foundation model APIs, vector stores, and deterministic fallback posture."
      />
      <Card className="p-5">
        {aspects.length === 0 ? (
          <EmptyState title="No AI Dependency Aspects Recorded" description="AI runtime dependencies reported to S04 Evidence Integrity appear here." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {aspects.map((a, idx) => (
              <div key={String(a.aspectId || idx)} className="rounded-xl border border-slate-200 p-3">
                <div className="font-bold text-slate-950">{String(a.modelName || a.provider || 'AI Dependency')}</div>
                <div className="font-mono-code mt-1 text-slate-600">{JSON.stringify(a)}</div>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}
