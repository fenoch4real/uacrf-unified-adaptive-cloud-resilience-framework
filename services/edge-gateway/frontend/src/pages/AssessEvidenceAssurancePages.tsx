import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { FileCheck2, Lock, Plus, ShieldAlert } from 'lucide-react';
import { edgeGet, edgePost, formatEnumLabel, formatIso, riskTone } from '../lib/api';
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

export function AssessPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const assessments: any[] = data.assessments || [];
  const journeys: any[] = data.journeys || [];
  const rollups: any[] = data.rollups || [];
  const services: any[] = data.services || [];
  const sharedResources: any[] = data.sharedResources || [];
  const certifications: any[] = data.certifications || [];
  const [selectedJourneyId, setSelectedJourneyId] = useState('');
  const [svcCid, setSvcCid] = useState(String(journeys[0]?.canonicalId || ''));
  const [scenario, setScenario] = useState('');

  const svcById = new Map<string, any>();
  for (const s of services) {
    if (s.serviceId) svcById.set(String(s.serviceId), s);
  }

  function handleSelectJourney(jId: string) {
    setSelectedJourneyId(jId);
    const ru = rollups.find((r) => String(r.journey?.journeyId) === jId);
    if (!ru) return;
    const firstCap = (ru.capabilities || []).find((c: any) => svcById.has(String(c.targetId)));
    const firstSvc = firstCap ? svcById.get(String(firstCap.targetId)) : null;
    if (firstSvc?.canonicalId) {
      setSvcCid(String(firstSvc.canonicalId));
    } else if (ru.journey?.name) {
      setSvcCid(`urn:uacrf:journey:${String(ru.journey.name).toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`);
    }
  }

  async function runAssessment(e: React.FormEvent) {
    e.preventDefault();
    const targetRollup =
      rollups.find((r) => String(r.journey?.journeyId) === selectedJourneyId) ||
      rollups.find((r) =>
        (r.capabilities || []).some((c: any) => String(svcById.get(String(c.targetId))?.canonicalId) === svcCid),
      ) ||
      rollups[0];
    const targetJourney = targetRollup?.journey || journeys.find((j) => String(j.canonicalId) === svcCid || String(j.journeyId) === svcCid) || journeys[0];
    const linkedCids = (targetRollup?.capabilities || [])
      .map((c: any) => svcById.get(String(c.targetId))?.canonicalId)
      .filter(Boolean)
      .map(String);
    const scoped = linkedCids.length > 0 ? linkedCids : [svcCid];

    const assessRes = await edgePost('/v1/assessments', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      journeyCanonicalId: String(targetJourney?.canonicalId || `urn:uacrf:journey:${String(targetJourney?.name || svcCid).toLowerCase().replace(/[^a-z0-9-]+/g, '-')}`),
      journeyName: String(targetJourney?.name || svcCid),
      failureScenario: scenario,
      scopedServices: scoped,
      recoveryCandidate: 'alternate-secondary-region',
      serviceOwnerId: bootstrap.actorId,
      serviceOwnerName: bootstrap.actorName,
      graphRevision: 'rev-1',
    });
    const res = await edgePost('/v1/path-certifications', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      assessmentId: assessRes.ok ? assessRes.data?.assessmentId : undefined,
      serviceCanonicalId: svcCid,
      primaryPathId: `primary-${scenario.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 20)}`,
      alternatePathId: 'alternate-secondary-region',
      primaryCorrelationDomains: { REGION: 'us-east-1', ZONE: 'us-east-1a' },
      alternateCorrelationDomains: { REGION: 'us-west-2', ZONE: 'us-west-2b' },
      graphRevision: 'rev-1',
    });
    if (res.ok) {
      onNotify('success', `9-Domain Failover Certification: ${res.data?.certificationStatus || 'CERTIFIED'}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || assessRes.error || 'Path certification failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Failover Safety Checks & Signed Audit Reports"
        title="Failure Risk Checks & Assessments"
        subtitle="Check whether your backup cloud path can truly survive a primary outage without hitting hidden shared locks (KMS, IdP, DNS), and generate tamper-proof review reports."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Run Bounded Assessment</h2>
          <form onSubmit={runAssessment} className="space-y-3">
            {journeys.length > 0 && (
              <Field label="Target Customer Journey" htmlFor="assessJourneySelect">
                <select
                  id="assessJourneySelect"
                  aria-label="Target Customer Journey"
                  value={selectedJourneyId}
                  onChange={(e) => handleSelectJourney(e.target.value)}
                  className={INPUT_CLS}
                >
                  <option value="">-- Select Registered Journey (Optional) --</option>
                  {journeys.map((j: any) => (
                    <option key={String(j.journeyId)} value={String(j.journeyId)}>
                      {String(j.name)}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            <Field label="Service / Journey Canonical ID" htmlFor="assessJourneyCid">
              <input id="assessJourneyCid" aria-label="journeyCid" value={svcCid} onChange={(e) => setSvcCid(e.target.value)} placeholder="e.g. urn:uacrf:service:checkout" className={INPUT_CLS} required />
            </Field>
            <Field label="Failure Scenario" htmlFor="assessScenario">
              <input id="assessScenario" aria-label="scenario" value={scenario} onChange={(e) => setScenario(e.target.value)} placeholder="e.g. us-east-1 Primary Control-Plane Loss" className={INPUT_CLS} required />
            </Field>
            {sharedResources.length > 0 && (
              <div className="rounded-lg border border-amber-200 bg-amber-50/70 px-3 py-2 text-[11px] text-amber-900">
                {sharedResources.length} shared control plane(s) tracked in S06 will be verified automatically during P5 certification.
              </div>
            )}
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <FileCheck2 className="h-3.5 w-3.5" /> Execute Path Certification (P5)
            </button>
          </form>
        </Card>
        <Card className="min-w-0 p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Assessment Reports ({assessments.length})</h2>
          {assessments.length === 0 ? (
            <EmptyState title="No Assessments Executed Yet" description="Run a bounded resilience assessment to generate P1 signed decision envelopes." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {assessments.map((a) => (
                <Link
                  key={String(a.assessmentId)}
                  to={`/assess/${String(a.assessmentId)}/report`}
                  className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3.5 transition hover:border-emerald-400 hover:bg-emerald-50/20"
                >
                  <div className="min-w-0">
                    <div className="truncate font-bold text-slate-950">{String(a.journeyName || a.failureScenario || a.journeyCanonicalId)}</div>
                    <div className="font-mono-code truncate text-[11px] text-slate-500">{String(a.assessmentId)} · {formatIso(a.updatedAt || a.assessedAt)}</div>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <Pill tone={riskTone(a.conclusionStatus || a.outcomeState)}>{formatEnumLabel(a.conclusionStatus || a.reportStatus || 'DRAFT')}</Pill>
                    <Pill tone="slate">{String(a.reportStatus || 'DRAFT_REVIEW_REQUIRED')}</Pill>
                    <span className="font-semibold text-emerald-700">Review &amp; Seal →</span>
                  </div>
                </Link>
              ))}
            </div>
          )}
          {certifications.length > 0 && (
            <div className="mt-5 border-t border-slate-200 pt-4">
              <div className="mb-2 text-xs font-semibold text-slate-700">9-Domain Path Certifications ({certifications.length})</div>
              <div className="space-y-1.5 text-xs">
                {certifications.slice(0, 6).map((c) => (
                  <div key={String(c.certificationId)} className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-slate-50 px-3 py-2">
                    <span className="font-mono-code min-w-0 break-all text-slate-700">{String(c.serviceCanonicalId)} · {String(c.primaryPathId)} → {String(c.alternatePathId)}</span>
                    <Pill tone={riskTone(c.certificationStatus)}>{formatEnumLabel(c.certificationStatus)}</Pill>
                  </div>
                ))}
              </div>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function AssessReportPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const assessment = data.assessment || {};
  const reviews: any[] = data.reviews || [];
  const certifications: any[] = data.certifications || [];
  const assessmentId = String(assessment.assessmentId || '');

  async function sealEnvelope() {
    if (!assessmentId) return;
    const res = await edgePost(`/v1/assessments/${assessmentId}/envelopes?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`, {});
    if (res.ok) {
      onNotify('success', `RS256 P1 Decision Envelope sealed (${String(res.data?.envelopeId || '').slice(0, 12)}).`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to seal decision envelope');
    }
  }

  async function submitReview(reviewType: 'TECHNICAL' | 'INDEPENDENT') {
    if (!assessmentId) return;
    const res = await edgePost(`/v1/assessments/${assessmentId}/reviews`, {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      reviewType,
      reviewerName: bootstrap.actorName || 'Platform Reviewer',
      outcome: 'APPROVED',
      notes: `${reviewType} assessment review signed via portal`,
    });
    if (res.ok) {
      onNotify('success', `${formatEnumLabel(reviewType)} review approved.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Review submission failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="RS256 P1 Envelope Report"
        title={String(assessment.journeyName || assessment.failureScenario || 'Assessment Report')}
        subtitle={assessmentId}
        actions={
          <div className="flex flex-wrap gap-2">
            <button type="button" onClick={() => submitReview('TECHNICAL')} className={BTN_SECONDARY}>
              Approve Technical Review
            </button>
            <button type="button" onClick={() => submitReview('INDEPENDENT')} className={BTN_SECONDARY}>
              Approve Independent Review
            </button>
            <button type="button" onClick={sealEnvelope} className={BTN_PRIMARY}>
              Seal RS256 P1 Envelope
            </button>
            <Link to="/assess" className={BTN_SECONDARY}>← Back to Assessments</Link>
          </div>
        }
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">P1 Sealed Assessment Verdict</h2>
          <div className="grid gap-3 sm:grid-cols-3 text-xs">
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Report Status</div>
              <div className="mt-1.5"><Pill tone={assessment.reportStatus === 'ISSUED' ? 'emerald' : 'amber'}>{formatEnumLabel(assessment.reportStatus || 'DRAFT_REVIEW_REQUIRED')}</Pill></div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Conclusion</div>
              <div className="mt-1.5"><Pill tone={riskTone(assessment.conclusionStatus)}>{formatEnumLabel(assessment.conclusionStatus || 'INSUFFICIENT_EVIDENCE')}</Pill></div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Updated Timestamp</div>
              <div className="mt-1.5 font-semibold text-slate-950">{formatIso(assessment.updatedAt || assessment.assessedAt)}</div>
            </div>
          </div>

          {assessment.latestEnvelope && (
            <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/50 p-3.5 text-xs">
              <div className="font-semibold text-emerald-950">RS256 P1 Decision Envelope Sealed</div>
              <div className="font-mono-code mt-1 text-emerald-900 break-all">
                SHA-256: {String(assessment.latestEnvelope.payloadSha256 || '')} · Sealed by {String(assessment.latestEnvelope.sealedBy || '')}
              </div>
            </div>
          )}

          <div className="mt-4 rounded-xl border border-slate-200 p-4 text-xs">
            <div className="font-semibold text-slate-950">9-Domain Path Proofs ({certifications.length})</div>
            {certifications.length === 0 ? (
              <p className="mt-1 text-slate-500">Evaluated failure scenario: {String(assessment.failureScenario || 'Bounded Multi-Region')}</p>
            ) : (
              <div className="mt-2 space-y-2">
                {certifications.slice(0, 5).map((c) => (
                  <div key={String(c.certificationId)} className="flex items-center justify-between rounded-lg bg-slate-50 px-3 py-2">
                    <span className="font-mono-code text-slate-800">{String(c.journeyCanonicalId || c.serviceCanonicalId)}</span>
                    <Pill tone={riskTone(c.certificationStatus)}>{formatEnumLabel(c.certificationStatus)}</Pill>
                  </div>
                ))}
              </div>
            )}
          </div>

          <RawJsonToggle label="View Signed P1 Envelope JSON" data={assessment} />
        </Card>
        <Card className="min-w-0 p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Two-Person Reviewer Sign-Offs</h2>
          <div className="space-y-2.5 text-xs">
            <div className="rounded-xl border border-slate-200 p-3">
              <div className="flex items-center justify-between font-bold text-slate-950">
                <span>Technical Review</span>
                <Pill tone={assessment.technicalReviewStatus === 'APPROVED' ? 'emerald' : 'amber'}>{formatEnumLabel(assessment.technicalReviewStatus || 'PENDING')}</Pill>
              </div>
              <div className="mt-1 text-slate-600">{String(assessment.technicalReviewerName || 'Awaiting technical reviewer')}</div>
            </div>
            <div className="rounded-xl border border-slate-200 p-3">
              <div className="flex items-center justify-between font-bold text-slate-950">
                <span>Independent Review</span>
                <Pill tone={assessment.independentReviewStatus === 'APPROVED' ? 'emerald' : 'amber'}>{formatEnumLabel(assessment.independentReviewStatus || 'PENDING')}</Pill>
              </div>
              <div className="mt-1 text-slate-600">{String(assessment.independentReviewerName || 'Awaiting distinct independent reviewer')}</div>
            </div>
            {reviews.map((r, i) => (
              <div key={String(r.reviewId || i)} className="rounded-xl border border-slate-200 p-3">
                <div className="font-bold">{String(r.reviewerName || 'Reviewer')} · {String(r.decision)}</div>
                <div className="text-slate-600">{String(r.rationale || '')}</div>
              </div>
            ))}
          </div>
        </Card>
      </div>
    </div>
  );
}

export function EvidencePage({ bootstrap, data, onNotify }: PageProps) {
  const packages: any[] = data.packages || [];
  const [wormObjectKey, setWormObjectKey] = useState('');
  const [wormResult, setWormResult] = useState<any | null>(null);

  async function verifyWormBlob(e: React.FormEvent) {
    e.preventDefault();
    const key = wormObjectKey.trim();
    if (!key) return;
    const res = await edgeGet(`/v1/evidence/blobs/verify?tenantId=${bootstrap.tenantId}&objectKey=${encodeURIComponent(key)}`);
    if (res.ok) {
      setWormResult(res.data);
      onNotify('success', `Verified immutable WORM object integrity for ${key}.`);
    } else {
      setWormResult({ verified: false, objectKey: key, error: res.error || 'WORM blob not found' });
      onNotify('error', res.error || 'Immutable WORM blob not found');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S04 Evidence Integrity · WORM Object Lock"
        title="Immutable Evidence Vault & Quality"
        subtitle="Cryptographically sealed artifacts stored with S3 Object Lock COMPLIANCE retention and RFC 8785 canonical digests."
      />
      <SubNavTabs
        activeTo="/evidence"
        tabs={[
          { to: '/evidence', label: 'Evidence Vault (WORM)' },
          { to: '/evidence/quality', label: 'Qualification Gates' },
        ]}
      />
      <Card className="mb-5 p-4 text-xs">
        <form onSubmit={verifyWormBlob} className="flex flex-wrap items-end gap-2.5">
          <div className="min-w-[240px] flex-1">
            <label htmlFor="wormObjectKeyInput" className="mb-1 block font-semibold text-slate-700">
              Verify WORM Object Key (S3 Object Lock / RFC 8785 Digest)
            </label>
            <input
              id="wormObjectKeyInput"
              value={wormObjectKey}
              onChange={(e) => setWormObjectKey(e.target.value)}
              placeholder="e.g. worm://11111111-.../evidence/.../item.json"
              className={`${INPUT_CLS} font-mono-code text-[11px]`}
              required
            />
          </div>
          <button type="submit" className={BTN_PRIMARY}>
            Verify WORM Blob
          </button>
        </form>
        {wormResult && (
          <pre className="font-mono-code mt-3 overflow-x-auto rounded-lg bg-slate-950 p-2.5 text-[11px] text-emerald-300">
            {JSON.stringify(wormResult, null, 2)}
          </pre>
        )}
      </Card>
      <Card className="p-5">
        {packages.length === 0 ? (
          <EmptyState
            title="No Evidence Packages Yet"
            description="Telemetry qualification and sealed assessments create immutable WORM evidence bundles here."
            action={
              <div className="flex flex-wrap justify-center gap-2">
                <Link to="/assess" className={BTN_PRIMARY}>Assess &amp; Seal P1 Report</Link>
                <Link to="/evidence/quality" className={BTN_SECONDARY}>Open Qualification Gates</Link>
              </div>
            }
          />
        ) : (
          <div className="space-y-2.5 text-xs">
            {packages.map((pkg) => {
              const items: any[] = Array.isArray(pkg.items) ? pkg.items : [];
              const firstItem = items.length > 0 ? items[0] : null;
              const digest = pkg.packageDigest || firstItem?.payloadDigest || pkg.graphRevision || 'PENDING';
              const ts = pkg.updatedAt || pkg.createdAt || firstItem?.capturedAt;
              const readiness = pkg.qualificationState || pkg.completenessStatus || pkg.observedState || 'QUALIFIED';
              return (
                <div key={String(pkg.packageId)} className="rounded-xl border border-slate-200 p-3.5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-2 font-bold text-slate-950">
                        <Lock className="h-3.5 w-3.5 text-emerald-700" />
                        {String(pkg.serviceName || pkg.serviceCanonicalId)}
                      </div>
                      <div className="font-mono-code mt-1 text-slate-500">
                        {String(pkg.packageId)} · Items: {String(pkg.availableCount ?? 0)}/{String(pkg.totalRequiredCount ?? 0)} · Digest: {String(digest).slice(0, 20)}
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      <Pill tone={riskTone(readiness)}>{String(readiness)}</Pill>
                      <span className="text-slate-500">{formatIso(ts)}</span>
                      <a
                        href={`/api/v1/evidence/packages/${String(pkg.packageId)}/export?tenantId=${bootstrap.tenantId}&environmentId=${bootstrap.environmentId}`}
                        target="_blank"
                        rel="noopener noreferrer"
                        className={BTN_SECONDARY}
                      >
                        Verify / Export Bundle ↗
                      </a>
                    </div>
                  </div>
                  {items.length > 0 && (
                    <div className="mt-2.5 grid gap-1.5 border-t border-slate-100 pt-2 sm:grid-cols-3">
                      {items.map((it) => (
                        <div key={String(it.itemId || it.itemKey)} className="flex items-center justify-between gap-2 rounded-lg bg-slate-50 px-2.5 py-1.5 text-[11px]">
                          <span className="truncate font-medium text-slate-800">{String(it.itemLabel || it.itemKey)}</span>
                          <Pill tone={riskTone(it.availabilityStatus === 'AVAILABLE' ? it.qualificationState : it.availabilityStatus)}>
                            {String(it.availabilityStatus === 'AVAILABLE' ? it.qualificationState : it.availabilityStatus)}
                          </Pill>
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
    </div>
  );
}

export function AssurancePage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const rooms: any[] = data.rooms || [];
  const crosswalk: any[] = data.crosswalk || [];
  const [auditorOrg, setAuditorOrg] = useState('');
  const [auditorEmail, setAuditorEmail] = useState('');
  const [framework, setFramework] = useState('EU DORA');
  const [cwFilter, setCwFilter] = useState('ALL');

  const uniqueCrosswalkFws = ['ALL', ...Array.from(new Set(crosswalk.map((c) => String(c.framework || ''))))];
  const visibleCrosswalk = cwFilter === 'ALL' ? crosswalk : crosswalk.filter((c) => String(c.framework) === cwFilter);

  async function createRoom(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/assurance-rooms', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      auditorOrganization: auditorOrg,
      recipientEmail: auditorEmail,
      frameworks: [framework],
      ttlHours: 72,
      createdBy: bootstrap.actorName,
    });
    if (res.ok) {
      onNotify('success', `Assurance room "${auditorOrg}" created cleanly.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Failed to create assurance room');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Regulator & Board Portal · 13 Regulatory Standards"
        title="External Assurance Rooms & 13-Framework OSCAL Crosswalk"
        subtitle="Provide read-only cryptographic verification bundles, 13-framework technical control mappings, and OSCAL 1.1.2 SSP exports to external auditors."
        actions={
          <a href="/settings/admin-suite/oscal-ssp" className={BTN_PRIMARY}>
            Download OSCAL 1.1.2 SSP
          </a>
        }
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Open Assurance Room</h2>
          <form onSubmit={createRoom} className="space-y-3">
            <Field label="Audit Firm / Organization" htmlFor="assureOrgInput">
              <input id="assureOrgInput" aria-label="auditorOrg" value={auditorOrg} onChange={(e) => setAuditorOrg(e.target.value)} className={INPUT_CLS} placeholder="e.g. Q4 External DORA Audit Firm" required />
            </Field>
            <Field label="External Auditor Email" htmlFor="assureEmailInput">
              <input id="assureEmailInput" aria-label="auditorEmail" type="email" value={auditorEmail} onChange={(e) => setAuditorEmail(e.target.value)} className={INPUT_CLS} placeholder="e.g. auditor@firm.com" required />
            </Field>
            <Field label="Compliance Framework (13 Standards)" htmlFor="assureFwSelect">
              <select id="assureFwSelect" aria-label="framework" value={framework} onChange={(e) => setFramework(e.target.value)} className={INPUT_CLS}>
                <option value="EU DORA">EU DORA</option>
                <option value="SOC 2">SOC 2 Type II</option>
                <option value="ISO 27001">ISO/IEC 27001</option>
                <option value="ISO 22301">ISO 22301</option>
                <option value="ISO 42001">ISO/IEC 42001 (AI)</option>
                <option value="GDPR / CCPA">GDPR / CCPA</option>
                <option value="NIST AI RMF / EU AI Act">NIST AI RMF / EU AI Act</option>
                <option value="UK PRA / FCA / NYDFS">UK PRA / FCA / NYDFS</option>
                <option value="PCI DSS v4.0">PCI DSS v4.0</option>
                <option value="HIPAA">HIPAA / HITECH</option>
                <option value="FedRAMP">FedRAMP High (OSCAL)</option>
                <option value="EU NIS2 / NERC CIP">EU NIS2 / NERC CIP</option>
                <option value="NIST SSDF / SLSA">NIST SSDF / SLSA</option>
              </select>
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <Plus className="h-3.5 w-3.5" /> Provision Assurance Room
            </button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Provisioned Assurance Rooms ({rooms.length})</h2>
          {rooms.length === 0 ? (
            <EmptyState title="No Assurance Rooms Provisioned" description="Create an auditor room beside this panel to bundle evidence digests cleanly." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {rooms.map((r) => (
                <div key={String(r.roomId)} className="flex items-center justify-between rounded-xl border border-slate-200 p-3.5">
                  <div>
                    <div className="flex items-center gap-2 font-bold text-slate-950">
                      <ShieldAlert className="h-4 w-4 text-emerald-700" />
                      {String(r.auditorOrganization || r.title || 'External Audit Room')}
                    </div>
                    <div className="mt-1 text-slate-600">{String(r.recipientEmail || r.auditorEmail || 'External Auditor')} · {formatIso(r.createdAt)}</div>
                  </div>
                  <Pill tone="emerald">{String((r.frameworks && r.frameworks[0]) || r.framework || 'EU DORA')}</Pill>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <Card className="mt-6 p-5">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="font-display text-base font-bold text-slate-950">
              Live 13-Framework / {crosswalk.length || 15}-Control Compliance Crosswalk
            </h2>
            <p className="text-xs text-slate-600">
              Technical control mappings automatically exported inside UACRF OSCAL 1.1.2 System Security Plans.
            </p>
          </div>
          <select
            aria-label="Filter compliance crosswalk by framework"
            value={cwFilter}
            onChange={(e) => setCwFilter(e.target.value)}
            className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-900"
          >
            {uniqueCrosswalkFws.map((fw) => (
              <option key={fw} value={fw}>{fw === 'ALL' ? `All Frameworks (${crosswalk.length})` : fw}</option>
            ))}
          </select>
        </div>
        {visibleCrosswalk.length === 0 ? (
          <EmptyState title="Crosswalk Loading" description="Control mappings load from S14 reporting crosswalk service." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-left text-xs">
              <thead>
                <tr className="border-b border-slate-200 bg-slate-50 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="px-3 py-2">Framework</th>
                  <th className="px-3 py-2">Control ID</th>
                  <th className="px-3 py-2">Objective</th>
                  <th className="px-3 py-2">UACRF Mechanism</th>
                  <th className="px-3 py-2">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {visibleCrosswalk.map((row, idx) => (
                  <tr key={`${row.framework}-${row.controlId}-${idx}`} className="hover:bg-slate-50/70">
                    <td className="px-3 py-2 font-bold text-slate-950">{String(row.framework || '--')}</td>
                    <td className="font-mono-code px-3 py-2 text-slate-700">{String(row.controlId || '--')}</td>
                    <td className="px-3 py-2 font-medium text-slate-900">{String(row.domain || row.controlTitle || '--')}</td>
                    <td className="px-3 py-2 text-slate-600">{String(row.uacrfEnforcementMechanism || row.implementedMechanism || '--')}</td>
                    <td className="px-3 py-2"><Pill tone="emerald">{String(row.technicalStatus || row.status || 'IMPLEMENTED')}</Pill></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
}
