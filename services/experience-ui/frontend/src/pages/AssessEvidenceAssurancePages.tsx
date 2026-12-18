import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { FileCheck2, Lock, Plus, ShieldAlert } from 'lucide-react';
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

export function AssessPage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const assessments: any[] = data.assessments || [];
  const journeys: any[] = data.journeys || [];
  const [svcCid, setSvcCid] = useState(String(journeys[0]?.canonicalId || 'urn:uacrf:service:checkout'));
  const [scenario, setScenario] = useState('us-east-1 Primary Control-Plane Loss');

  async function runAssessment(e: React.FormEvent) {
    e.preventDefault();
    const res = await edgePost('/v1/path-certifications', {
      tenantId: bootstrap.tenantId,
      environmentId: bootstrap.environmentId,
      serviceCanonicalId: svcCid,
      primaryPathId: `primary-${scenario.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 20)}`,
      alternatePathId: 'alternate-secondary-region',
      primaryCorrelationDomains: { REGION: 'us-east-1', ZONE: 'us-east-1a', KMS_KEY: 'kms-primary', IDP: 'idp-primary', DNS: 'dns-primary' },
      alternateCorrelationDomains: { REGION: 'us-west-2', ZONE: 'us-west-2b', KMS_KEY: 'kms-secondary', IDP: 'idp-secondary', DNS: 'dns-secondary' },
      graphRevision: 'rev-1',
    });
    if (res.ok) {
      onNotify('success', `9-Domain Failover Certification: ${res.data?.certificationStatus || 'CERTIFIED'}.`);
      onRefresh();
    } else {
      onNotify('error', res.error || 'Path certification failed');
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="S07 Assessments & RS256 P1 Decision Envelopes"
        title="Resilience Assessments & Counterfactual Replay"
        subtitle="Simulate failure scenarios across 9 failure domains and produce RS256-signed P1 envelopes with independent reviewer sign-off."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Run Bounded Assessment</h2>
          <form onSubmit={runAssessment} className="space-y-3">
            <Field label="Service / Journey Canonical ID" htmlFor="assessJourneyCid">
              <input id="assessJourneyCid" aria-label="journeyCid" value={svcCid} onChange={(e) => setSvcCid(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <Field label="Failure Scenario" htmlFor="assessScenario">
              <input id="assessScenario" aria-label="scenario" value={scenario} onChange={(e) => setScenario(e.target.value)} className={INPUT_CLS} required />
            </Field>
            <button type="submit" className={`${BTN_PRIMARY} w-full`}>
              <FileCheck2 className="h-3.5 w-3.5" /> Execute Path Certification (P5)
            </button>
          </form>
        </Card>
        <Card className="p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Assessment Reports ({assessments.length})</h2>
          {assessments.length === 0 ? (
            <EmptyState title="No Assessments Executed Yet" description="Run a bounded resilience assessment to generate P1 signed decision envelopes." />
          ) : (
            <div className="space-y-2.5 text-xs">
              {assessments.map((a) => (
                <Link
                  key={String(a.assessmentId)}
                  to={`/assess/${String(a.assessmentId)}/report`}
                  className="flex items-center justify-between rounded-xl border border-slate-200 p-3.5 transition hover:border-emerald-400"
                >
                  <div>
                    <div className="font-bold text-slate-950">{String(a.journeyName || a.failureScenario || a.journeyCanonicalId)}</div>
                    <div className="font-mono-code text-slate-500">{String(a.assessmentId)} · {formatIso(a.assessedAt)}</div>
                  </div>
                  <div className="flex items-center gap-2">
                    <Pill tone={riskTone(a.outcomeState)}>{String(a.outcomeState || 'EVALUATED')}</Pill>
                    <span className="font-display text-sm font-bold text-slate-950">{String(a.overallScore ?? '--')}</span>
                  </div>
                </Link>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function AssessReportPage({ data }: PageProps) {
  const assessment = data.assessment || {};
  const reviews: any[] = data.reviews || [];
  const certifications: any[] = data.certifications || [];
  return (
    <div>
      <PageHeader
        eyebrow="RS256 P1 Envelope Report"
        title={String(assessment.journeyName || assessment.failureScenario || 'Assessment Report')}
        subtitle={String(assessment.assessmentId || '')}
        actions={<Link to="/assess" className={BTN_SECONDARY}>← Back to Assessments</Link>}
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="min-w-0 p-5 lg:col-span-8">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">P1 Sealed Assessment Verdict</h2>
          <div className="grid gap-3 sm:grid-cols-3 text-xs">
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Overall Score</div>
              <div className="font-display mt-1 text-2xl font-bold text-slate-950">{String(assessment.overallScore ?? '--')}</div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Outcome State</div>
              <div className="mt-1.5"><Pill tone={riskTone(assessment.outcomeState)}>{formatEnumLabel(assessment.outcomeState || 'EVALUATED')}</Pill></div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
              <div className="text-slate-500">Assessed Timestamp</div>
              <div className="mt-1.5 font-semibold text-slate-950">{formatIso(assessment.assessedAt)}</div>
            </div>
          </div>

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
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Reviewer Sign-Offs ({reviews.length})</h2>
          {reviews.length === 0 ? (
            <EmptyState title="Awaiting Independent Review" description="No formal sign-off comments attached yet." />
          ) : (
            <div className="space-y-2 text-xs">
              {reviews.map((r, i) => (
                <div key={String(r.reviewId || i)} className="rounded-xl border border-slate-200 p-3">
                  <div className="font-bold">{String(r.reviewerName || 'Reviewer')} · {String(r.decision)}</div>
                  <div className="text-slate-600">{String(r.rationale || '')}</div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function EvidencePage({ data }: PageProps) {
  const packages: any[] = data.packages || [];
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
      <Card className="p-5">
        {packages.length === 0 ? (
          <EmptyState title="No Evidence Packages Yet" description="Telemetry qualification and recovery validations seal immutable evidence bundles here." />
        ) : (
          <div className="space-y-2.5 text-xs">
            {packages.map((pkg) => (
              <div key={String(pkg.packageId)} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 p-3.5">
                <div>
                  <div className="flex items-center gap-2 font-bold text-slate-950">
                    <Lock className="h-3.5 w-3.5 text-emerald-700" />
                    {String(pkg.serviceName || pkg.serviceCanonicalId)}
                  </div>
                  <div className="font-mono-code mt-1 text-slate-500">
                    {String(pkg.packageId)} · SHA256: {String(pkg.packageDigest || '--').slice(0, 18)}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <Pill tone={riskTone(pkg.qualificationState)}>{String(pkg.qualificationState || 'QUALIFIED')}</Pill>
                  <span className="text-slate-500">{formatIso(pkg.createdAt)}</span>
                </div>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}

export function AssurancePage({ bootstrap, data, onRefresh, onNotify }: PageProps) {
  const rooms: any[] = data.rooms || [];
  const [auditorOrg, setAuditorOrg] = useState('Q4 External DORA Audit Firm');
  const [auditorEmail, setAuditorEmail] = useState('auditor@external-firm.example');
  const [framework, setFramework] = useState('DORA');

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
        eyebrow="Regulator & Board Portal"
        title="External Assurance Rooms (DORA · SOC 2 · ISO 27001 · FedRAMP)"
        subtitle="Provide read-only cryptographic verification bundles and OSCAL 1.1.2 SSP crosswalks to external auditors."
      />
      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-4">
          <h2 className="font-display mb-3 text-base font-bold text-slate-950">Open Assurance Room</h2>
          <form onSubmit={createRoom} className="space-y-3">
            <Field label="Audit Firm / Organization" htmlFor="assureOrgInput">
              <input id="assureOrgInput" aria-label="auditorOrg" value={auditorOrg} onChange={(e) => setAuditorOrg(e.target.value)} className={INPUT_CLS} placeholder="Audit Organization" required />
            </Field>
            <Field label="External Auditor Email" htmlFor="assureEmailInput">
              <input id="assureEmailInput" aria-label="auditorEmail" type="email" value={auditorEmail} onChange={(e) => setAuditorEmail(e.target.value)} className={INPUT_CLS} placeholder="auditor@firm.com" required />
            </Field>
            <Field label="Compliance Framework" htmlFor="assureFwSelect">
              <select id="assureFwSelect" aria-label="framework" value={framework} onChange={(e) => setFramework(e.target.value)} className={INPUT_CLS}>
                <option value="DORA">EU DORA</option>
                <option value="SOC2">SOC 2 Type II</option>
                <option value="ISO27001">ISO/IEC 27001</option>
                <option value="FEDRAMP">FedRAMP High</option>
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
            <EmptyState title="No Assurance Rooms Provisioned" description="Create an auditor room above to bundle evidence digests cleanly." />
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
                  <Pill tone="emerald">{String((r.frameworks && r.frameworks[0]) || r.framework || 'DORA')}</Pill>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
